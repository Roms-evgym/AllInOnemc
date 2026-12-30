package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;

final class VirtualEnderChestManager implements Listener {
    private final ServerToolkit plugin;
    private final File file;
    private final YamlConfiguration data;

    VirtualEnderChestManager(ServerToolkit plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "enderchests.yml");
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            try { file.createNewFile(); } catch (IOException ex) { plugin.getLogger().warning("Could not create enderchests.yml: " + ex.getMessage()); }
        }
        this.data = YamlConfiguration.loadConfiguration(file);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    ItemStack[] contents(UUID owner) {
        ItemStack[] result = new ItemStack[54];
        java.util.List<?> stored = data.getList("players." + owner + ".contents");
        if (stored != null) for (int i = 0; i < Math.min(54, stored.size()); i++)
            if (stored.get(i) instanceof ItemStack stack) result[i] = stack.clone();
        return result;
    }

    void setContents(UUID owner, ItemStack[] contents) {
        java.util.List<ItemStack> copy = new java.util.ArrayList<>(54);
        for (int i = 0; i < 54; i++) copy.add(i < contents.length && contents[i] != null ? contents[i].clone() : null);
        data.set("players." + owner + ".contents", copy);
        save();
    }

    void open(Player player) {
        if (!player.hasPermission("servertoolkit.echest.use")) {
            player.sendMessage(ChatColor.RED + "Du hast keine Berechtigung für /echest.");
            return;
        }
        boolean doubleChest = player.hasPermission("servertoolkit.echest.double");
        int size = doubleChest ? 54 : 27;
        String title = doubleChest ? "§5Enderchest +" : "§5Enderchest";
        Inventory inventory = Bukkit.createInventory(new Holder(player.getUniqueId()), size, title);
        java.util.List<?> stored = data.getList("players." + player.getUniqueId() + ".contents");
        if (stored != null) {
            for (int i = 0; i < Math.min(size, stored.size()); i++) {
                Object item = stored.get(i);
                if (item instanceof ItemStack stack) inventory.setItem(i, stack.clone());
            }
        }
        player.openInventory(inventory);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder holder)) return;
        String path = "players." + holder.owner + ".contents";
        java.util.List<ItemStack> contents = new java.util.ArrayList<>(Arrays.asList(top.getContents()));
        if (top.getSize() == 27) {
            java.util.List<?> previous = data.getList(path);
            for (int i = 27; i < 54; i++) {
                Object old = previous != null && previous.size() > i ? previous.get(i) : null;
                contents.add(old instanceof ItemStack stack ? stack.clone() : null);
            }
        }
        data.set(path, contents);
        save();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer().getOpenInventory().getTopInventory().getHolder() instanceof Holder)
            event.getPlayer().closeInventory();
    }

    private void save() {
        try { data.save(file); }
        catch (IOException ex) { plugin.getLogger().severe("Could not save enderchests: " + ex.getMessage()); }
    }

    private static final class Holder implements InventoryHolder {
        private final UUID owner;
        private Holder(UUID owner) { this.owner = owner; }
        @Override public Inventory getInventory() { return null; }
    }
}
