package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class SettingsManager implements Listener {
    private static final String[] CATEGORIES = {"Gameplay", "Chat", "Privatsphäre", "Interface", "Benachrichtigungen"};
    private final ServerToolkit plugin;
    private final File file;
    private final YamlConfiguration data;

    SettingsManager(ServerToolkit plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "player-settings.yml");
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            try { file.createNewFile(); }
            catch (IOException ex) { plugin.getLogger().warning("Could not create player-settings.yml: " + ex.getMessage()); }
        }
        this.data = YamlConfiguration.loadConfiguration(file);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    void open(Player player) { open(player, 0); }

    private void open(Player player, int category) {
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        for (int i = 0; i < CATEGORIES.length; i++) {
            final int selected = i;
            options.add(new PopupMenuManager.MenuOption(
                    (i == category ? "§a▰ " : "§c▸ ") + CATEGORIES[i],
                    i == category ? "Aktuelle Kategorie" : "Kategorie öffnen",
                    () -> open(player, selected)));
        }

        List<Setting> settings = settingsFor(category);
        for (Setting setting : settings) {
            boolean enabled = get(player.getUniqueId(), setting.key, setting.defaultValue);
            options.add(new PopupMenuManager.MenuOption(
                    (enabled ? "§a● " : "§c○ ") + setting.title + (enabled ? "  §aAN" : "  §cAUS"),
                    setting.description + " · Zum Umschalten auswählen",
                    () -> {
                        UUID id = player.getUniqueId();
                        data.set("players." + id + "." + setting.key,
                                !get(id, setting.key, setting.defaultValue));
                        save();
                        clickSound(player);
                        open(player, category);
                    }));
        }
        options.add(new PopupMenuManager.MenuOption("§cSchließen", "Einstellungsmenü schließen", () -> {}));
        plugin.popupMenuManager().showMenu(player, "§8AllInOne §c» §fSettings",
                "§7Wähle links eine Kategorie. Rechts kannst du die Einstellungen umschalten.\n"
                        + "§8Rot = AUS · §aGrün = AN", options);
    }

    private List<Setting> settingsFor(int category) {
        return switch (category) {
            case 0 -> List.of(new Setting("mob-spawns-nearby", "Mob-Spawns in deiner Nähe",
                    "Natürliche Mob-Spawns im Umkreis von 24 Blöcken unterdrücken.", true));
            case 1 -> List.of(new Setting("chat-tips", "Chat-Hinweise",
                            "Tipps und Info-Nachrichten anzeigen.", true),
                    new Setting("private-messages", "Private Nachrichten",
                            "Private Nachrichten erlauben.", true));
            case 2 -> List.of();
            case 3 -> List.of(new Setting("menu-sounds", "Menü-Sounds",
                    "Klick- und Öffnungssounds in Menüs abspielen.", true));
            case 4 -> List.of(new Setting("join-messages", "Join-Nachrichten",
                            "Deine Beitrittsnachricht im Chat anzeigen.", true),
                    new Setting("death-messages", "Todesnachrichten",
                            "Deine Todesnachricht im Chat anzeigen.", true));
            default -> List.of();
        };
    }

    private void clickSound(Player player) {
        if (get(player.getUniqueId(), "menu-sounds", true))
            player.playSound(player.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 0.45f, 1.15f);
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        if (!get(event.getPlayer().getUniqueId(), "join-messages", true)) event.joinMessage(null);
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        if (!get(event.getPlayer().getUniqueId(), "join-messages", true)) event.quitMessage(null);
    }

    @EventHandler public void onDeath(PlayerDeathEvent event) {
        if (!get(event.getEntity().getUniqueId(), "death-messages", true)) event.deathMessage(null);
    }

    boolean[] snapshot(UUID player) {
        return new boolean[]{get(player, "mob-spawns-nearby", true), get(player, "chat-tips", true),
                get(player, "private-messages", true), get(player, "menu-sounds", true),
                get(player, "join-messages", true), get(player, "death-messages", true)};
    }

    void applySnapshot(UUID player, boolean[] values) {
        if (values == null || values.length != 6) return;
        String base = "players." + player + ".";
        String[] keys = {"mob-spawns-nearby", "chat-tips", "private-messages", "menu-sounds", "join-messages", "death-messages"};
        for (int i = 0; i < keys.length; i++) data.set(base + keys[i], values[i]);
        save();
    }

    boolean enabled(UUID player, String setting, boolean fallback) { return get(player, setting, fallback); }

    private boolean get(UUID player, String setting, boolean fallback) {
        return data.getBoolean("players." + player + "." + setting, fallback);
    }

    @EventHandler public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof LivingEntity)) return;
        double radiusSquared = 24.0 * 24.0;
        for (Player player : entity.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(entity.getLocation()) <= radiusSquared
                    && !get(player.getUniqueId(), "mob-spawns-nearby", true)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    String exportData() { return data.saveToString(); }
    void importData(String yaml) throws IOException {
        data.loadFromString(yaml);
        data.save(file);
    }
    private void save() {
        try {
            data.save(file);
            if (plugin.networkSyncManager() != null) plugin.networkSyncManager().publishShared("settings", data.saveToString());
        } catch (IOException ex) { plugin.getLogger().severe("Could not save player settings: " + ex.getMessage()); }
    }

    private record Setting(String key, String title, String description, boolean defaultValue) {}
}
