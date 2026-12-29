package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class SettingsManager implements Listener {
    private final ServerToolkit plugin;
    private final File file;
    private final YamlConfiguration data;

    SettingsManager(ServerToolkit plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "player-settings.yml");
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            try { file.createNewFile(); } catch (IOException ex) { plugin.getLogger().warning("Could not create player-settings.yml: " + ex.getMessage()); }
        }
        this.data = YamlConfiguration.loadConfiguration(file);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    void open(Player player) {
        UUID id = player.getUniqueId();
        String base = "players." + id;
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        boolean mobSpawns = data.getBoolean(base + ".mob-spawns-nearby", true);
        boolean chatTips = data.getBoolean(base + ".chat-tips", true);
        boolean privateMessages = data.getBoolean(base + ".private-messages", true);
        options.add(new PopupMenuManager.MenuOption(
                (mobSpawns ? "§a✓ " : "§c✗ ") + "Mob-Spawns in deiner Nähe",
                mobSpawns ? "Natürliche Mob-Spawns in deiner Nähe erlauben." : "Natürliche Mob-Spawns in deiner Nähe blockieren.",
                () -> { data.set(base + ".mob-spawns-nearby", !mobSpawns); save(); open(player); }));
        options.add(new PopupMenuManager.MenuOption(
                (chatTips ? "§a✓ " : "§c✗ ") + "Chat-Hinweise",
                "Tipps und Info-Nachrichten ein- oder ausschalten.",
                () -> { data.set(base + ".chat-tips", !chatTips); save(); open(player); }));
        options.add(new PopupMenuManager.MenuOption(
                (privateMessages ? "§a✓ " : "§c✗ ") + "Private Nachrichten",
                "Private Nachrichten erlauben oder blockieren.",
                () -> { data.set(base + ".private-messages", !privateMessages); save(); open(player); }));
        options.add(new PopupMenuManager.MenuOption("§7Schließen", "Einstellungen schließen.", () -> {}));
        plugin.popupMenuManager().showMenu(player, "§8Spieler-Einstellungen", "§7Klicke auf eine Einstellung zum Umschalten.", options);
    }

    boolean[] snapshot(UUID player) {
        String base = "players." + player + ".";
        return new boolean[]{data.getBoolean(base + "mob-spawns-nearby", true), data.getBoolean(base + "chat-tips", true), data.getBoolean(base + "private-messages", true)};
    }

    void applySnapshot(UUID player, boolean[] values) {
        if (values == null || values.length != 3) return;
        String base = "players." + player + ".";
        data.set(base + "mob-spawns-nearby", values[0]);
        data.set(base + "chat-tips", values[1]);
        data.set(base + "private-messages", values[2]);
        save();
    }

    boolean enabled(UUID player, String setting, boolean fallback) {
        return data.getBoolean("players." + player + "." + setting, fallback);
    }

    @EventHandler
    public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof LivingEntity)) return;
        double radiusSquared = 24.0 * 24.0;
        for (Player player : entity.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(entity.getLocation()) <= radiusSquared
                    && !enabled(player.getUniqueId(), "mob-spawns-nearby", true)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void save() {
        try { data.save(file); }
        catch (IOException ex) { plugin.getLogger().severe("Could not save player settings: " + ex.getMessage()); }
    }
}
