package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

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
            try { file.createNewFile(); } catch (IOException ex) { plugin.getLogger().warning("Could not create player-settings.yml: " + ex.getMessage()); }
        }
        this.data = YamlConfiguration.loadConfiguration(file);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    void open(Player player) { open(player, 0); }

    private void open(Player player, int category) {
        SettingsHolder holder = new SettingsHolder(category);
        Inventory inv = Bukkit.createInventory(holder, 54, "§8AllInOne §c» §fSettings");
        holder.inventory = inv;
        paintFrame(inv);
        inv.setItem(4, item(Material.REPEATER, "§c§lALLINONE SETTINGS",
                "§7Wähle links eine Kategorie.", "§7Änderungen werden sofort gespeichert."));
        Material[] icons = {Material.IRON_SWORD, Material.BOOK, Material.ENDER_EYE, Material.COMPARATOR, Material.BELL};
        for (int i = 0; i < CATEGORIES.length; i++) {
            boolean selected = i == category;
            inv.setItem(new int[]{10,19,28,37,46}[i], item(selected ? Material.LIME_STAINED_GLASS : Material.RED_STAINED_GLASS,
                    (selected ? "§a§l» " : "§c") + CATEGORIES[i],
                    selected ? "§aAusgewählt" : "§7Klicken zum Öffnen"));
        }
        inv.setItem(49, item(Material.BARRIER, "§cSchließen", "§7Menü schließen"));
        List<Setting> settings = settingsFor(category);
        int[] slots = {12,13,14,15,16,21,22,23,24,25,30,31,32,33,34,39,40,41,42,43};
        int index = 0;
        for (Setting setting : settings) {
            if (index >= slots.length) break;
            boolean enabled = get(player.getUniqueId(), setting.key, setting.defaultValue);
            inv.setItem(slots[index++], item(enabled ? Material.LIME_DYE : Material.RED_DYE,
                    (enabled ? "§a§l✓ " : "§c§l✕ ") + setting.title,
                    "§7" + setting.description,
                    enabled ? "§aStatus: AN" : "§cStatus: AUS",
                    "§eKlicken zum Umschalten"));
        }
        player.openInventory(inv);
    }

    private List<Setting> settingsFor(int category) {
        return switch (category) {
            case 0 -> List.of(new Setting("mob-spawns-nearby", "Mob-Spawns in deiner Nähe", "Natürliche Mob-Spawns im Umkreis von 24 Blöcken.", true));
            case 1 -> List.of(new Setting("chat-tips", "Chat-Hinweise", "Tipps und Info-Nachrichten anzeigen.", true));
            case 2 -> List.of(new Setting("private-messages", "Private Nachrichten", "Private Nachrichten erlauben.", true));
            case 3 -> List.of(new Setting("menu-sounds", "Menü-Sounds", "Klick- und Öffnungssounds in Menüs abspielen.", true));
            case 4 -> List.of(
                    new Setting("join-messages", "Join-Nachrichten", "Deine Beitrittsnachricht im Chat anzeigen.", true),
                    new Setting("death-messages", "Todesnachrichten", "Deine Todesnachricht im Chat anzeigen.", true));
            default -> List.of();
        };
    }

    private ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(List.of(lore));
        stack.setItemMeta(meta);
        return stack;
    }

    private void paintFrame(Inventory inv) {
        ItemStack red = item(Material.RED_STAINED_GLASS_PANE, " ");
        ItemStack green = item(Material.LIME_STAINED_GLASS_PANE, " ");
        for (int slot = 0; slot < 54; slot++) {
            int row = slot / 9, col = slot % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) inv.setItem(slot, (col <= 2) ? red : green);
        }
        for (int slot : new int[]{11,20,29,38,47}) inv.setItem(slot, item(Material.GRAY_STAINED_GLASS_PANE, " "));
    }

    @EventHandler public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !(event.getView().getTopInventory().getHolder() instanceof SettingsHolder holder)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        int slot = event.getRawSlot();
        if (slot == 49) { player.closeInventory(); return; }
        int[] categorySlots = {10,19,28,37,46};
        for (int i = 0; i < categorySlots.length; i++) {
            if (slot == categorySlots[i]) {
                clickSound(player);
                open(player, i);
                return;
            }
        }
        List<Setting> settings = settingsFor(holder.category);
        int[] optionSlots = {12,13,14,15,16,21,22,23,24,25,30,31,32,33,34,39,40,41,42,43};
        for (int i = 0; i < settings.size(); i++) {
            if (slot == optionSlots[i]) {
                Setting setting = settings.get(i);
                UUID id = player.getUniqueId();
                data.set("players." + id + "." + setting.key, !get(id, setting.key, setting.defaultValue));
                save();
                clickSound(player);
                open(player, holder.category);
                return;
            }
        }
    }

    @EventHandler public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SettingsHolder) event.setCancelled(true);
    }

    private void clickSound(Player player) {
        if (get(player.getUniqueId(), "menu-sounds", true))
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.45f, 1.15f);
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
        String base = "players." + player + ".";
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

    private void save() {
        try { data.save(file); }
        catch (IOException ex) { plugin.getLogger().severe("Could not save player settings: " + ex.getMessage()); }
    }

    private record Setting(String key, String title, String description, boolean defaultValue) {}
    private static final class SettingsHolder implements InventoryHolder {
        private final int category;
        private Inventory inventory;
        private SettingsHolder(int category) { this.category = category; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
