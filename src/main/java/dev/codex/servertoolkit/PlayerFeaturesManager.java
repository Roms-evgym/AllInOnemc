package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class PlayerFeaturesManager implements CommandExecutor, Listener {
    private final ServerToolkit plugin;
    private final NamespacedKey actionKey;
    private final Set<UUID> pendingShopSearch = new HashSet<>();
    private final Map<UUID, Map<UUID, Boolean>> incomingRequests = new HashMap<>();

    public PlayerFeaturesManager(ServerToolkit plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, "player_features_action");
        plugin.getConfig().addDefault("rtp.worlds.survival", "world");
        plugin.getConfig().addDefault("rtp.worlds.nether", "world_nether");
        plugin.getConfig().addDefault("rtp.worlds.end", "world_the_end");
        plugin.getConfig().addDefault("rtp.min-radius", 500);
        plugin.getConfig().addDefault("rtp.max-radius", 5000);
        plugin.getConfig().addDefault("shop.items.DIAMOND.price", 250.0);
        plugin.getConfig().addDefault("shop.items.IRON_INGOT.price", 12.0);
        plugin.getConfig().addDefault("shop.items.GOLD_INGOT.price", 20.0);
        plugin.getConfig().addDefault("shop.items.EMERALD.price", 100.0);
        plugin.getConfig().addDefault("shop.items.ENDER_PEARL.price", 35.0);
        plugin.getConfig().addDefault("shop.items.GOLDEN_APPLE.price", 150.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.DIAMOND.price", 350.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.IRON_INGOT.price", 18.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.GOLD_INGOT.price", 28.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.EMERALD.price", 140.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.ENDER_PEARL.price", 65.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.GOLDEN_APPLE.price", 220.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.GOLDEN_CARROT.price", 35.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.OBSIDIAN.price", 90.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.TOTEM_OF_UNDYING.price", 2500.0);
        plugin.getConfig().addDefault("lifesteal.shop.items.NETHERITE_INGOT.price", 1800.0);
        plugin.getConfig().addDefault("lifesteal.sell-prices.default", 1.0);
        plugin.getConfig().addDefault("lifesteal.sell-prices.custom-multiplier", 5.0);
        plugin.getConfig().addDefault("lifesteal.sell-prices.DIAMOND", 75.0);
        plugin.getConfig().addDefault("lifesteal.sell-prices.IRON_INGOT", 4.0);
        plugin.getConfig().addDefault("lifesteal.sell-prices.GOLD_INGOT", 7.0);
        plugin.getConfig().addDefault("lifesteal.sell-prices.EMERALD", 30.0);
        plugin.getConfig().addDefault("lifesteal.sell-prices.OBSIDIAN", 12.0);
        plugin.getConfig().addDefault("lifesteal.sell-prices.NETHERITE_INGOT", 500.0);
        plugin.getConfig().addDefault("sell-prices.default", 1.0);
        plugin.getConfig().addDefault("sell-prices.custom-multiplier", 5.0);
        plugin.getConfig().addDefault("sell-prices.DIAMOND", 50.0);
        plugin.getConfig().addDefault("sell-prices.IRON_INGOT", 3.0);
        plugin.getConfig().addDefault("sell-prices.GOLD_INGOT", 5.0);
        plugin.getConfig().addDefault("sell-prices.EMERALD", 20.0);
        plugin.getConfig().addDefault("sell-prices.COAL", 1.0);
        plugin.getConfig().addDefault("sell-prices.RAW_IRON", 2.0);
        plugin.getConfig().addDefault("sell-prices.RAW_GOLD", 3.0);
        plugin.getConfig().addDefault("sell-prices.COPPER_INGOT", 0.5);
        plugin.getConfig().addDefault("sell-prices.WHEAT", 0.25);
        plugin.getConfig().addDefault("sell-prices.CARROT", 0.25);
        plugin.getConfig().addDefault("sell-prices.POTATO", 0.25);
        plugin.getConfig().addDefault("sell-prices.SUGAR_CANE", 0.2);
        plugin.getConfig().options().copyDefaults(true);
        populateAllSellPrices("sell-prices");
        populateAllSellPrices("lifesteal.sell-prices");
        plugin.saveConfig();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }


    /**
     * Gives every item material supported by the running Paper version an explicit
     * per-item sell price. Existing administrator-defined values are never overwritten.
     * Newly introduced Minecraft items are automatically added on the next startup.
     */
    private void populateAllSellPrices(String path) {
        plugin.getConfig().addDefault(path + ".default", 0.25);
        plugin.getConfig().addDefault(path + ".custom-multiplier", 5.0);
        ConfigurationSection section = plugin.getConfig().getConfigurationSection(path);
        for (Material material : Material.values()) {
            if (!material.isItem() || material.isAir()) continue;
            String key = path + "." + material.name();
            if (plugin.getConfig().contains(key)) continue;
            plugin.getConfig().set(key, defaultSellPrice(material));
        }
    }

    private double defaultSellPrice(Material material) {
        String id = material.name();
        if (id.equals("DIAMOND")) return 50.0;
        if (id.equals("EMERALD")) return 20.0;
        if (id.equals("NETHERITE_INGOT")) return 500.0;
        if (id.equals("NETHERITE_SCRAP")) return 125.0;
        if (id.equals("ANCIENT_DEBRIS")) return 100.0;
        if (id.equals("TOTEM_OF_UNDYING")) return 250.0;
        if (id.equals("ELYTRA")) return 1000.0;
        if (id.equals("TRIDENT")) return 180.0;
        if (id.equals("MACE")) return 300.0;
        if (id.equals("HEART_OF_THE_SEA")) return 100.0;
        if (id.equals("NETHER_STAR")) return 500.0;
        if (id.equals("ENCHANTED_GOLDEN_APPLE")) return 300.0;
        if (id.equals("GOLDEN_APPLE")) return 30.0;
        if (id.equals("SHULKER_SHELL")) return 35.0;
        if (id.equals("DRAGON_BREATH")) return 20.0;
        if (id.equals("WITHER_SKELETON_SKULL")) return 75.0;
        if (id.equals("BLAZE_ROD")) return 4.0;
        if (id.equals("ENDER_PEARL")) return 5.0;
        if (id.equals("ENDER_EYE")) return 8.0;
        if (id.equals("SLIME_BALL")) return 2.0;
        if (id.equals("GUNPOWDER")) return 1.5;
        if (id.equals("STRING")) return 0.5;
        if (id.equals("BONE")) return 0.5;
        if (id.equals("LEATHER")) return 1.0;
        if (id.equals("ROTTEN_FLESH")) return 0.15;
        if (id.equals("SPIDER_EYE")) return 0.5;
        if (id.equals("PHANTOM_MEMBRANE")) return 3.0;
        if (id.equals("COAL") || id.equals("CHARCOAL")) return 1.0;
        if (id.equals("IRON_INGOT")) return 3.0;
        if (id.equals("GOLD_INGOT")) return 5.0;
        if (id.equals("COPPER_INGOT")) return 0.5;
        if (id.equals("RAW_IRON")) return 2.0;
        if (id.equals("RAW_GOLD")) return 3.0;
        if (id.equals("RAW_COPPER")) return 0.35;
        if (id.equals("LAPIS_LAZULI")) return 2.0;
        if (id.equals("REDSTONE")) return 1.0;
        if (id.equals("QUARTZ")) return 1.5;
        if (id.equals("AMETHYST_SHARD")) return 2.0;
        if (id.equals("WHEAT") || id.equals("CARROT") || id.equals("POTATO")) return 0.25;
        if (id.equals("SUGAR_CANE")) return 0.2;
        if (id.equals("NETHER_WART")) return 0.5;
        if (id.equals("BAMBOO")) return 0.15;
        if (id.equals("CACTUS")) return 0.2;
        if (id.equals("PUMPKIN") || id.equals("MELON")) return 0.5;
        if (id.endsWith("_LOG") || id.endsWith("_WOOD") || id.endsWith("_STEM") || id.endsWith("_HYPHAE")) return 0.5;
        if (id.endsWith("_PLANKS")) return 0.3;
        if (id.endsWith("_SAPLING") || id.endsWith("_PROPAGULE")) return 0.2;
        if (id.endsWith("_LEAVES")) return 0.15;
        if (id.endsWith("_SEEDS")) return 0.15;
        if (id.endsWith("_FLOWER") || id.endsWith("_TULIP") || id.endsWith("_ORCHID")) return 0.2;
        if (id.endsWith("_WOOL")) return 0.4;
        if (id.endsWith("_CARPET")) return 0.2;
        if (id.endsWith("_GLASS")) return 0.35;
        if (id.endsWith("_CONCRETE") || id.endsWith("_TERRACOTTA")) return 0.3;
        if (id.endsWith("_ORE")) return 2.0;
        if (id.endsWith("_BLOCK")) {
            if (id.startsWith("DIAMOND_")) return 450.0;
            if (id.startsWith("EMERALD_")) return 180.0;
            if (id.startsWith("NETHERITE_")) return 4500.0;
            if (id.startsWith("GOLD_")) return 45.0;
            if (id.startsWith("IRON_")) return 27.0;
            if (id.startsWith("COPPER_")) return 4.5;
            if (id.startsWith("COAL_")) return 9.0;
            if (id.startsWith("LAPIS_")) return 18.0;
            if (id.startsWith("REDSTONE_")) return 9.0;
        }
        if (id.startsWith("NETHERITE_") && (id.endsWith("_SWORD") || id.endsWith("_PICKAXE")
                || id.endsWith("_AXE") || id.endsWith("_SHOVEL") || id.endsWith("_HOE")
                || id.endsWith("_HELMET") || id.endsWith("_CHESTPLATE")
                || id.endsWith("_LEGGINGS") || id.endsWith("_BOOTS"))) return 650.0;
        if (id.startsWith("DIAMOND_") && (id.endsWith("_SWORD") || id.endsWith("_PICKAXE")
                || id.endsWith("_AXE") || id.endsWith("_SHOVEL") || id.endsWith("_HOE")
                || id.endsWith("_HELMET") || id.endsWith("_CHESTPLATE")
                || id.endsWith("_LEGGINGS") || id.endsWith("_BOOTS"))) return 80.0;
        if (id.startsWith("IRON_") && (id.endsWith("_SWORD") || id.endsWith("_PICKAXE")
                || id.endsWith("_AXE") || id.endsWith("_SHOVEL") || id.endsWith("_HOE")
                || id.endsWith("_HELMET") || id.endsWith("_CHESTPLATE")
                || id.endsWith("_LEGGINGS") || id.endsWith("_BOOTS"))) return 12.0;
        if (id.endsWith("_SWORD") || id.endsWith("_PICKAXE") || id.endsWith("_AXE")
                || id.endsWith("_SHOVEL") || id.endsWith("_HOE")) return 2.0;
        if (id.endsWith("_HELMET") || id.endsWith("_CHESTPLATE")
                || id.endsWith("_LEGGINGS") || id.endsWith("_BOOTS")) return 3.0;
        if (material.isBlock()) return 0.1;
        if (id.endsWith("_STEW") || id.endsWith("_SOUP")) return 2.0;
        if (id.endsWith("_COOKED") || id.startsWith("COOKED_")) return 1.0;
        if (id.endsWith("_SPAWN_EGG")) return 15.0;
        if (id.endsWith("_POTION") || id.equals("POTION") || id.equals("SPLASH_POTION")
                || id.equals("LINGERING_POTION")) return 5.0;
        if (id.endsWith("_BOAT") || id.endsWith("_CHEST_BOAT")) return 2.0;
        if (id.endsWith("_MINECART")) return 5.0;
        return 0.25;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Dieser Befehl ist nur im Spiel verfügbar.");
            return true;
        }
        String root = label.toLowerCase(Locale.ROOT);
        if (plugin.combatStatsManager() != null && plugin.combatStatsManager().isInCombat(player)
                && !player.isOp() && !player.hasPermission("servertoolkit.admin")
                && !player.hasPermission("servertoolkit.combat.bypass")
                && (root.equals("shop") || root.equals("rtp") || root.equals("tpa") || root.equals("tpahere")
                    || root.equals("tpaccept") || root.equals("tpdeny") || root.equals("ah")
                    || root.equals("order") || root.equals("orders") || root.equals("home")
                    || root.equals("homes") || root.equals("sethome") || root.equals("delhome"))) {
            player.sendMessage(color("&cDiese Aktion ist während eines Kampfes gesperrt."));
            return true;
        }
        switch (root) {
            case "shop" -> openShop(player);
            case "sell" -> { if (args.length == 0) openSellMenu(player); else sell(player, args); }
            case "rtp" -> openRtpMenu(player);
            case "tpa" -> sendRequest(player, args, false);
            case "tpahere" -> sendRequest(player, args, true);
            case "tpaccept" -> acceptRequest(player, args);
            case "tpdeny" -> denyRequest(player, args);
            default -> { return false; }
        }
        return true;
    }


    private String shopItemsPath() {
        return plugin.isLifestealMode() ? "lifesteal.shop.items" : "shop.items";
    }

    private String sellPricesPath() {
        return plugin.isLifestealMode() ? "lifesteal.sell-prices" : "sell-prices";
    }

    private boolean isCustomSellItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta.hasDisplayName() || meta.hasLore() || meta.hasCustomModelData()
                || !meta.getPersistentDataContainer().getKeys().isEmpty();
    }

    private double sellUnitPrice(ItemStack item) {
        String path = sellPricesPath();
        double configured = plugin.getConfig().getDouble(path + "." + item.getType().name(), -1);
        double base = configured > 0 ? configured : plugin.getConfig().getDouble(path + ".default", 1.0);
        if (isCustomSellItem(item)) base *= Math.max(1.0, plugin.getConfig().getDouble(path + ".custom-multiplier", 5.0));
        return Double.isFinite(base) && base > 0 ? base : 1.0;
    }

    private SellResult processSellStack(Player player, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return new SellResult(0, 0);
        ItemStack snapshot = stack.clone();
        double unitPrice = sellUnitPrice(snapshot);
        MarketManager.OrderSaleResult orderSale = plugin.marketManager() == null
                ? new MarketManager.OrderSaleResult(0, 0)
                : plugin.marketManager().sellToBestOrders(player, snapshot, unitPrice);
        int orderSold = Math.min(snapshot.getAmount(), orderSale.amount());
        int remainder = snapshot.getAmount() - orderSold;
        double total = orderSale.total();
        if (remainder > 0) {
            double normalTotal = unitPrice * remainder;
            if (plugin.economyManager().deposit(player.getUniqueId(), normalTotal)) total += normalTotal;
            else remainder = 0;
        }
        int sold = orderSold + remainder;
        stack.setAmount(snapshot.getAmount() - sold);
        return new SellResult(sold, total);
    }

    private record SellResult(int amount, double total) {}

    private void openShop(Player player) { openShop(player, 0, "name", ""); }

    private void openShop(Player player, int page, String sort, String query) {
        if (plugin.combatStatsManager() != null && plugin.combatStatsManager().isInCombat(player)
                && !player.isOp() && !player.hasPermission("servertoolkit.admin")
                && !player.hasPermission("servertoolkit.combat.bypass")) {
            player.closeInventory(); player.sendMessage(color("&cDu kannst den Shop während eines Kampfes nicht öffnen.")); return;
        }
        ConfigurationSection items = plugin.getConfig().getConfigurationSection(shopItemsPath());
        ShopHolder holder = new ShopHolder(); holder.page = Math.max(0, page); holder.sort = sort; holder.query = query;
        Inventory inventory = Bukkit.createInventory(holder, 54, color(plugin.isLifestealMode() ? "&c&lLifesteal-Shop" : "&6&lServer-Shop"));
        holder.inventory = inventory;
        List<String> ids = new ArrayList<>();
        if (items != null) for (String id : items.getKeys(false)) {
            Material material = Material.matchMaterial(id);
            double price = plugin.getConfig().getDouble(shopItemsPath() + "." + id + ".price", -1);
            if (material == null || !material.isItem() || material.isAir() || price <= 0) continue;
            if (!(pretty(id) + " " + id).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) continue;
            ids.add(id);
        }
        if ("price_low".equals(sort)) ids.sort(java.util.Comparator.comparingDouble(id -> plugin.getConfig().getDouble(shopItemsPath() + "." + id + ".price")));
        else if ("price_high".equals(sort)) ids.sort(java.util.Comparator.comparingDouble((String id) -> plugin.getConfig().getDouble(shopItemsPath() + "." + id + ".price")).reversed());
        else ids.sort(String.CASE_INSENSITIVE_ORDER);
        int pages = Math.max(1, (ids.size() + 44) / 45); holder.page = Math.min(holder.page, pages - 1);
        int start = holder.page * 45;
        for (int index = start; index < Math.min(ids.size(), start + 45); index++) {
            String id = ids.get(index); Material material = Material.matchMaterial(id);
            double price = plugin.getConfig().getDouble(shopItemsPath() + "." + id + ".price", -1);
            int amount = Math.max(1, Math.min(64, plugin.getConfig().getInt(shopItemsPath() + "." + id + ".amount", 1)));
            ItemStack display = new ItemStack(material, amount); ItemMeta meta = display.getItemMeta();
            meta.setDisplayName(color("&e" + pretty(id)));
            meta.setLore(List.of(color("&7Preis: &6" + price + " Coins"), color("&aKlicken zum Kaufen")));
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "buy:" + id);
            display.setItemMeta(meta); inventory.setItem(index - start, display);
        }
        shopControl(inventory, 45, Material.ARROW, "&eVorherige Seite", "shop_prev");
        shopControl(inventory, 49, Material.HOPPER, "&bSortierung: " + ("price_low".equals(sort) ? "Preis ↑" : "price_high".equals(sort) ? "Preis ↓" : "Name"), "shop_sort");
        shopControl(inventory, 50, Material.COMPASS, "&aSuche: " + (query.isEmpty() ? "Alle" : query), "shop_search");
        shopControl(inventory, 53, Material.ARROW, "&eNächste Seite (" + (holder.page + 1) + "/" + pages + ")", "shop_next");
        if (ids.isEmpty()) player.sendMessage(color("&cKeine passenden Shop-Artikel gefunden."));
        player.openInventory(inventory);
    }

    private void shopControl(Inventory inventory, int slot, Material material, String name, String action) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name)); meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta); inventory.setItem(slot, item);
    }

    @EventHandler
    public void onShopSearchChat(AsyncPlayerChatEvent event) {
        if (!pendingShopSearch.remove(event.getPlayer().getUniqueId())) return;
        event.setCancelled(true); String query = event.getMessage().equalsIgnoreCase("abbrechen") ? "" : event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> { if (event.getPlayer().isOnline()) openShop(event.getPlayer(), 0, "name", query); });
    }

    private void buy(Player player, String id) {
        String path = shopItemsPath() + "." + id;
        Material material = Material.matchMaterial(id);
        double price = plugin.getConfig().getDouble(path + ".price", -1);
        int amount = Math.max(1, Math.min(64, plugin.getConfig().getInt(path + ".amount", 1)));
        if (material == null || !material.isItem() || material.isAir() || price <= 0) {
            player.sendMessage(color("&cDieser Artikel ist nicht verfügbar."));
            return;
        }
        ItemStack purchase = new ItemStack(material, amount);
        if (!canFit(player, purchase)) {
            player.sendMessage(color("&cNicht genug Platz im Inventar."));
            return;
        }
        if (!plugin.economyManager().withdraw(player.getUniqueId(), price)) {
            player.sendMessage(color("&cDu hast nicht genug Coins. Dein Guthaben: &e" + plugin.economyManager().formatted(player.getUniqueId())));
            return;
        }
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(purchase);
        if (!leftovers.isEmpty()) {
            plugin.economyManager().deposit(player.getUniqueId(), price);
            player.sendMessage(color("&cNicht genug Platz. Der Kauf wurde abgebrochen."));
            return;
        }
        player.sendMessage(color("&aGekauft: &f" + amount + "x " + pretty(id) + " &afür &6" + price + " Coins."));
    }

    private boolean canFit(Player player, ItemStack wanted) {
        int capacity = 0;
        int maxStack = wanted.getMaxStackSize();
        for (ItemStack existing : player.getInventory().getStorageContents()) {
            if (existing == null || existing.getType().isAir()) capacity += maxStack;
            else if (existing.isSimilar(wanted)) capacity += Math.max(0, maxStack - existing.getAmount());
            if (capacity >= wanted.getAmount()) return true;
        }
        return false;
    }

    private void openSellMenu(Player player) {
        SellHolder holder = new SellHolder();
        Inventory inventory = Bukkit.createInventory(holder, 54, color("&6&lVerkaufen"));
        holder.inventory = inventory;
        int slot = 0;
        double totalValue = 0;
        int sellableStacks = 0;
        for (int source = 0; source < player.getInventory().getStorageContents().length && slot < 45; source++) {
            ItemStack stack = player.getInventory().getItem(source);
            if (stack == null || stack.getType().isAir()) continue;
            double unit = sellUnitPrice(stack);
            double stackValue = unit * stack.getAmount();
            totalValue += stackValue;
            sellableStacks++;
            ItemStack display = stack.clone();
            ItemMeta meta = display.getItemMeta();
            meta.setLore(List.of(color("&7Mindestpreis pro Stück: &6" + unit + " Coins"),
                    color("&7Gesamtwert: &e" + stackValue + " Coins"),
                    color(isCustomSellItem(stack) ? "&dCustom-Item · Premiumpreis" : "&7Standard-Item"),
                    color("&eKlicken für Verkaufsoptionen")));
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "sellslot:" + source);
            display.setItemMeta(meta);
            inventory.setItem(slot++, display);
        }
        if (slot == 0) {
            player.sendMessage(color("&cDu hast keine verkaufbaren Gegenstände im Inventar."));
            return;
        }
        ItemStack sellAll = menuItem(Material.GOLD_INGOT,
                "&aAlles verkaufen",
                "sellall");
        ItemMeta allMeta = sellAll.getItemMeta();
        allMeta.setLore(List.of(color("&7" + sellableStacks + " Stapel"), color("&7Gesamtwert: &6" + totalValue + " Coins"),
                color("&eKlicken für Verkaufsbestätigung")));
        sellAll.setItemMeta(allMeta);
        inventory.setItem(49, sellAll);
        inventory.setItem(53, menuItem(Material.BARRIER, "&cSchließen", "close"));
        player.openInventory(inventory);
    }

    private void openSellConfirmation(Player player, int sourceSlot) {
        ItemStack stack = player.getInventory().getItem(sourceSlot);
        if (stack == null || stack.getType().isAir()) {
            player.sendMessage(color("&cDieser Gegenstand ist nicht mehr vorhanden."));
            openSellMenu(player);
            return;
        }
        double unit = sellUnitPrice(stack);
        double total = unit * stack.getAmount();
        SellConfirmHolder holder = new SellConfirmHolder();
        Inventory inventory = Bukkit.createInventory(holder, 27, color("&e&lVerkauf bestätigen"));
        holder.inventory = inventory;
        ItemStack preview = stack.clone();
        ItemMeta previewMeta = preview.getItemMeta();
        previewMeta.setLore(List.of(color("&7Menge: &f" + stack.getAmount()),
                color("&7Preis pro Stück: &6" + unit + " Coins"),
                color("&7Du erhältst: &a" + total + " Coins")));
        preview.setItemMeta(previewMeta);
        inventory.setItem(13, preview);
        ItemStack confirm = menuItem(Material.LIME_CONCRETE, "&aVerkaufen", "confirm_sell:" + sourceSlot);
        inventory.setItem(11, confirm);
        inventory.setItem(15, menuItem(Material.RED_CONCRETE, "&cAbbrechen", "cancel_sell"));
        player.openInventory(inventory);
    }

    private void openSellAllConfirmation(Player player) {
        double total = 0;
        int stacks = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack == null || stack.getType().isAir()) continue;
            double unit = sellUnitPrice(stack);
            total += unit * stack.getAmount();
            stacks++;
        }
        if (stacks == 0) { player.sendMessage(color("&cDu hast keine verkaufbaren Gegenstände.")); return; }
        SellConfirmHolder holder = new SellConfirmHolder();
        Inventory inventory = Bukkit.createInventory(holder, 27, color("&e&lAlles verkaufen?"));
        holder.inventory = inventory;
        ItemStack info = new ItemStack(Material.GOLD_INGOT);
        ItemMeta meta = info.getItemMeta();
        meta.setDisplayName(color("&6Alle verkaufbaren Gegenstände"));
        meta.setLore(List.of(color("&7Stapel: &f" + stacks), color("&7Gesamtbetrag: &a" + total + " Coins"),
                color("&cDiese Aktion kann nicht rückgängig gemacht werden.")));
        info.setItemMeta(meta);
        inventory.setItem(13, info);
        inventory.setItem(11, menuItem(Material.LIME_CONCRETE, "&aAlles verkaufen", "confirm_sell_all"));
        inventory.setItem(15, menuItem(Material.RED_CONCRETE, "&cAbbrechen", "cancel_sell"));
        player.openInventory(inventory);
    }

    private void sellSlot(Player player, int sourceSlot) {
        if (sourceSlot < 0 || sourceSlot >= player.getInventory().getStorageContents().length) return;
        ItemStack stack = player.getInventory().getItem(sourceSlot);
        if (stack == null || stack.getType().isAir()) { player.sendMessage(color("&cDieser Gegenstand ist nicht mehr vorhanden.")); openSellMenu(player); return; }
        String name = stack.hasItemMeta() && stack.getItemMeta().hasDisplayName()
                ? ChatColor.stripColor(stack.getItemMeta().getDisplayName()) : pretty(stack.getType().name());
        SellResult result = processSellStack(player, stack);
        if (stack.getAmount() <= 0) player.getInventory().setItem(sourceSlot, null);
        else player.getInventory().setItem(sourceSlot, stack);
        if (result.amount() > 0) player.sendMessage(color("&a" + result.amount() + "x " + name + " verkauft für &6" + result.total() + " Coins&a."));
        openSellMenu(player);
    }

    private void sellAll(Player player) {
        int sold = 0;
        double total = 0;
        for (int slot = 0; slot < player.getInventory().getStorageContents().length; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;
            SellResult result = processSellStack(player, stack);
            sold += result.amount(); total += result.total();
            if (stack.getAmount() <= 0) player.getInventory().setItem(slot, null);
            else player.getInventory().setItem(slot, stack);
        }
        if (sold == 0) { player.sendMessage(color("&cDu hast keine verkaufbaren Gegenstände.")); openSellMenu(player); return; }
        plugin.economyManager().deposit(player.getUniqueId(), total);
        player.sendMessage(color("&a" + sold + " Gegenstände für &6" + total + " Coins &averkauft."));
        openSellMenu(player);
    }

    private void sell(Player player, String[] args) {
        String mode = args.length == 0 ? "hand" : args[0].toLowerCase(Locale.ROOT);
        if (mode.equals("hand")) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) { player.sendMessage(color("&cHalte zuerst einen Gegenstand in der Haupthand.")); return; }
            String name = hand.hasItemMeta() && hand.getItemMeta().hasDisplayName()
                    ? ChatColor.stripColor(hand.getItemMeta().getDisplayName()) : pretty(hand.getType().name());
            SellResult result = processSellStack(player, hand);
            if (hand.getAmount() <= 0) player.getInventory().setItemInMainHand(null);
            else player.getInventory().setItemInMainHand(hand);
            if (result.amount() > 0) player.sendMessage(color("&aVerkauft: &f" + result.amount() + "x " + name + " &afür &6" + result.total() + " Coins."));
            return;
        }
        if (mode.equals("all")) {
            int sold = 0;
            double total = 0;
            for (int slot = 0; slot < player.getInventory().getStorageContents().length; slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                if (stack == null || stack.getType().isAir()) continue;
                SellResult result = processSellStack(player, stack);
                sold += result.amount(); total += result.total();
                if (stack.getAmount() <= 0) player.getInventory().setItem(slot, null);
                else player.getInventory().setItem(slot, stack);
            }
            if (sold == 0) { player.sendMessage(color("&cDu hast keine verkaufbaren Gegenstände im Inventar.")); return; }
            plugin.economyManager().deposit(player.getUniqueId(), total);
            player.sendMessage(color("&a" + sold + " Gegenstände für &6" + total + " Coins &averkauft."));
            return;
        }
        player.sendMessage(color("&cNutzung: /sell [hand|all]"));
    }

    private void openRtpMenu(Player player) {
        if (plugin.isLobbyMode()) { player.sendMessage(color("&cRTP ist auf der Lobby deaktiviert.")); return; }
        if (!player.hasPermission("servertoolkit.rtp")) { player.sendMessage(color("&cDafür hast du keine Rechte.")); return; }
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        addRtpOption(player, options, "survival", "Overworld", "world");
        addRtpOption(player, options, "nether", "Nether", "world_nether");
        addRtpOption(player, options, "end", "End", "world_the_end");
        plugin.popupMenuManager().showMenu(player, "AllInOneMC – Zufalls-Teleport", "Wähle eine Dimension.", options);
    }

    private void addRtpOption(Player player, List<PopupMenuManager.MenuOption> options,
                              String key, String label, String fallbackWorld) {
        String worldName = plugin.getConfig().getString("rtp.worlds." + key, fallbackWorld);
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            options.add(new PopupMenuManager.MenuOption(label + " (nicht verfügbar)",
                    "Welt nicht geladen: " + worldName, () -> player.sendMessage(color("&cDiese Welt ist nicht geladen."))));
        } else {
            options.add(new PopupMenuManager.MenuOption(label,
                    "Zufälliger sicherer Ort in " + label, () -> randomTeleport(player, key)));
        }
    }

    private void addRtpWorld(Inventory inv, int slot, String key, Material icon, String name, String lore) {
        String worldName = plugin.getConfig().getString("rtp.worlds." + key, switch (key) {
            case "nether" -> "world_nether";
            case "end" -> "world_the_end";
            default -> "world";
        });
        World world = Bukkit.getWorld(worldName);
        ItemStack item = new ItemStack(world == null ? Material.GRAY_DYE : icon);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        List<String> lines = new ArrayList<>();
        lines.add(color("&7" + lore));
        lines.add(color(world == null ? "&cWelt nicht geladen: " + worldName : "&eKlicken zum Teleportieren"));
        meta.setLore(lines);
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "rtp:" + key);
        item.setItemMeta(meta);
        inv.setItem(slot, item);
    }

    private void randomTeleport(Player player, String dimension) {
        String worldName = plugin.getConfig().getString("rtp.worlds." + dimension, "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) { player.sendMessage(color("&cDie Welt &f" + worldName + " &cist nicht geladen.")); return; }
        // No artificial RTP radius: sample the full usable area inside the world's own border.
        Location center = world.getWorldBorder().getCenter();
        double halfBorder = Math.max(32.0, world.getWorldBorder().getSize() / 2.0 - 16.0);
        for (int attempt = 0; attempt < 60; attempt++) {
            int x = (int) Math.floor(center.getX() + ThreadLocalRandom.current().nextDouble(-halfBorder, halfBorder));
            int z = (int) Math.floor(center.getZ() + ThreadLocalRandom.current().nextDouble(-halfBorder, halfBorder));
            Location candidate = dimension.equals("nether") ? safeNetherLocation(world, x, z) : safeSurfaceLocation(world, x, z);
            if (candidate == null) continue;
            player.closeInventory();
            player.teleport(candidate);
            player.sendMessage(color("&aDu wurdest sicher in &f" + dimension.toUpperCase(Locale.ROOT) + " &ateleportiert."));
            return;
        }
        player.sendMessage(color("&cKein sicherer Ort gefunden. Bitte versuche es erneut."));
    }

    private Location safeSurfaceLocation(World world, int x, int z) {
        Location probe = new Location(world, x + 0.5, world.getMinHeight(), z + 0.5);
        if (!world.getWorldBorder().isInside(probe)) return null;
        int y = world.getHighestBlockYAt(x, z);
        return safeAt(world, x, y, z);
    }

    private Location safeNetherLocation(World world, int x, int z) {
        Location probe = new Location(world, x + 0.5, world.getMinHeight(), z + 0.5);
        if (!world.getWorldBorder().isInside(probe)) return null;
        int top = Math.min(world.getMaxHeight() - 3, 120);
        int bottom = Math.max(world.getMinHeight() + 2, 32);
        for (int y = top; y >= bottom; y--) {
            Location safe = safeAt(world, x, y, z);
            if (safe != null) return safe;
        }
        return null;
    }

    private Location safeAt(World world, int x, int floorY, int z) {
        if (floorY <= world.getMinHeight() || floorY + 2 >= world.getMaxHeight()) return null;
        Block floor = world.getBlockAt(x, floorY, z);
        Block feet = world.getBlockAt(x, floorY + 1, z);
        Block head = world.getBlockAt(x, floorY + 2, z);
        if (!floor.getType().isSolid() || feet.getType().isSolid() || head.getType().isSolid()
                || feet.isLiquid() || head.isLiquid() || floor.isLiquid()) return null;
        Material material = floor.getType();
        if (material == Material.MAGMA_BLOCK || material == Material.CACTUS || material == Material.FIRE
                || material == Material.SOUL_FIRE || material == Material.CAMPFIRE || material == Material.SOUL_CAMPFIRE
                || material == Material.LAVA) return null;
        return new Location(world, x + 0.5, floorY + 1, z + 0.5);
    }

    private void sendRequest(Player requester, String[] args, boolean requestHere) {
        String command = requestHere ? "/tpahere" : "/tpa";
        if (args.length != 1) { requester.sendMessage(color("&cNutzung: " + command + " <Spieler>")); return; }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || target.equals(requester)) { requester.sendMessage(color("&cSpieler nicht gefunden oder ungültig.")); return; }

        Map<UUID, Boolean> requests = incomingRequests.computeIfAbsent(target.getUniqueId(), key -> new HashMap<>());
        if (requests.containsKey(requester.getUniqueId())) {
            requester.sendMessage(color("&cDu hast diesem Spieler bereits eine offene Teleportanfrage gesendet."));
            return;
        }
        requests.put(requester.getUniqueId(), requestHere);
        requester.sendMessage(color("&a" + (requestHere ? "Teleport-zu-mir-Anfrage" : "TPA-Anfrage")
                + " an &f" + target.getName() + " &agesendet."));
        target.sendMessage(color("&e" + requester.getName() + (requestHere
                ? " &7möchte dich zu sich teleportieren."
                : " &7möchte sich zu dir teleportieren.")));
        target.sendMessage(color("&a/tpaccept " + requester.getName() + " &7zum Annehmen oder &c/tpdeny "
                + requester.getName() + " &7zum Ablehnen. &8(60 Sekunden)"));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Map<UUID, Boolean> current = incomingRequests.get(target.getUniqueId());
            if (current != null && current.remove(requester.getUniqueId()) != null) {
                if (current.isEmpty()) incomingRequests.remove(target.getUniqueId());
                Player onlineRequester = Bukkit.getPlayer(requester.getUniqueId());
                Player onlineTarget = Bukkit.getPlayer(target.getUniqueId());
                if (onlineRequester != null) onlineRequester.sendMessage(color("&cDeine Teleportanfrage an " + target.getName() + " ist abgelaufen."));
                if (onlineTarget != null) onlineTarget.sendMessage(color("&7Die Teleportanfrage von " + requester.getName() + " ist abgelaufen."));
            }
        }, 1200L);
    }

    private UUID findPendingRequester(Player target, String[] args, String action) {
        Map<UUID, Boolean> requests = incomingRequests.get(target.getUniqueId());
        if (requests == null || requests.isEmpty()) {
            target.sendMessage(color("&cDu hast keine offenen Teleportanfragen."));
            return null;
        }
        if (args.length > 1) {
            target.sendMessage(color("&cNutzung: /" + action + " [Spieler]"));
            return null;
        }
        if (args.length == 0) {
            if (requests.size() != 1) {
                target.sendMessage(color("&eDu hast mehrere offene Anfragen. Bitte nutze &f/" + action + " <Spieler>&e."));
                target.sendMessage(color("&7Offene Anfragen: &f" + pendingRequesterNames(requests)));
                return null;
            }
            return requests.keySet().iterator().next();
        }
        String wanted = args[0];
        for (UUID requesterId : requests.keySet()) {
            Player requester = Bukkit.getPlayer(requesterId);
            if (requester != null && requester.getName().equalsIgnoreCase(wanted)) return requesterId;
        }
        target.sendMessage(color("&cKeine offene Anfrage von &f" + wanted + "&c gefunden."));
        target.sendMessage(color("&7Offene Anfragen: &f" + pendingRequesterNames(requests)));
        return null;
    }

    private String pendingRequesterNames(Map<UUID, Boolean> requests) {
        List<String> names = new ArrayList<>();
        for (UUID id : requests.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) names.add(player.getName());
        }
        return names.isEmpty() ? "keine" : String.join(", ", names);
    }

    private void acceptRequest(Player target, String[] args) {
        UUID requesterId = findPendingRequester(target, args, "tpaccept");
        if (requesterId == null) return;
        Map<UUID, Boolean> requests = incomingRequests.get(target.getUniqueId());
        boolean requestHere = Boolean.TRUE.equals(requests.remove(requesterId));
        if (requests.isEmpty()) incomingRequests.remove(target.getUniqueId());
        Player requester = Bukkit.getPlayer(requesterId);
        if (requester == null) { target.sendMessage(color("&cDer anfragende Spieler ist nicht mehr online.")); return; }
        if (requestHere) {
            target.teleport(requester.getLocation());
            target.sendMessage(color("&aDu hast die Anfrage angenommen und wurdest zu &f" + requester.getName() + " &ateleportiert."));
            requester.sendMessage(color("&a" + target.getName() + " hat angenommen und wurde zu dir teleportiert."));
        } else {
            requester.teleport(target.getLocation());
            requester.sendMessage(color("&aTPA angenommen. Du wurdest zu &f" + target.getName() + " &ateleportiert."));
            target.sendMessage(color("&aDu hast die TPA-Anfrage von &f" + requester.getName() + " &aangenommen."));
        }
    }

    private void denyRequest(Player target, String[] args) {
        UUID requesterId = findPendingRequester(target, args, "tpdeny");
        if (requesterId == null) return;
        Map<UUID, Boolean> requests = incomingRequests.get(target.getUniqueId());
        requests.remove(requesterId);
        if (requests.isEmpty()) incomingRequests.remove(target.getUniqueId());
        Player requester = Bukkit.getPlayer(requesterId);
        target.sendMessage(color("&7TPA-Anfrage von &f" + (requester == null ? "Spieler" : requester.getName()) + " &7abgelehnt."));
        if (requester != null) requester.sendMessage(color("&c" + target.getName() + " hat deine TPA-Anfrage abgelehnt."));
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!(holder instanceof ShopHolder) && !(holder instanceof RtpHolder)
                && !(holder instanceof SellHolder) && !(holder instanceof SellConfirmHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0 || event.getRawSlot() >= top.getSize()) return;
        ItemStack item = event.getCurrentItem();
        if (item == null || !item.hasItemMeta()) return;
        String action = item.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        if (holder instanceof SellConfirmHolder) {
            if (action.startsWith("confirm_sell:")) {
                try { sellSlot(player, Integer.parseInt(action.substring("confirm_sell:".length()))); }
                catch (NumberFormatException ignored) { player.sendMessage(color("&cUngültiger Inventarplatz.")); }
            } else if (action.equals("confirm_sell_all")) sellAll(player);
            else if (action.equals("cancel_sell")) openSellMenu(player);
            return;
        }
        if (holder instanceof SellHolder) {
            if (action.startsWith("sellslot:")) {
                try { openSellConfirmation(player, Integer.parseInt(action.substring("sellslot:".length()))); }
                catch (NumberFormatException ignored) { player.sendMessage(color("&cUngültiger Inventarplatz.")); }
            } else if (action.equals("sellall")) openSellAllConfirmation(player);
            else if (action.equals("close")) player.closeInventory();
            return;
        }
        if (holder instanceof ShopHolder shop) {
            if (plugin.combatStatsManager() != null && plugin.combatStatsManager().isInCombat(player)
                    && !player.isOp() && !player.hasPermission("servertoolkit.admin") && !player.hasPermission("servertoolkit.combat.bypass")) {
                player.closeInventory(); player.sendMessage(color("&cShop-Aktionen sind während eines Kampfes gesperrt.")); return;
            }
            if (action.equals("shop_prev")) openShop(player, Math.max(0, shop.page - 1), shop.sort, shop.query);
            else if (action.equals("shop_next")) openShop(player, shop.page + 1, shop.sort, shop.query);
            else if (action.equals("shop_sort")) openShop(player, 0, "name".equals(shop.sort) ? "price_low" : "price_low".equals(shop.sort) ? "price_high" : "name", shop.query);
            else if (action.equals("shop_search")) {
                pendingShopSearch.add(player.getUniqueId()); player.closeInventory();
                player.sendMessage(color("&eSchreibe den Suchbegriff in den Chat. &7'abbrechen' löscht die Suche."));
            } else if (action.startsWith("buy:")) buy(player, action.substring(4));
            return;
        }
        if (action.equals("close")) { player.closeInventory(); return; }
        if (action.startsWith("buy:")) buy(player, action.substring(4));
        if (action.startsWith("rtp:")) randomTeleport(player, action.substring(4));
    }

    @EventHandler
    public void onCombatRestrictedCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (plugin.combatStatsManager() == null || !plugin.combatStatsManager().isInCombat(player)
                || player.isOp() || player.hasPermission("servertoolkit.admin")
                || player.hasPermission("servertoolkit.combat.bypass")) return;
        String raw = event.getMessage();
        if (raw == null || !raw.startsWith("/")) return;
        String root = raw.substring(1).split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        int namespace = root.indexOf(':');
        if (namespace >= 0) root = root.substring(namespace + 1);
        Set<String> blocked = Set.of("tpa", "tpahere", "tpaccept", "tpdeny",
                "ah", "order", "orders", "home", "homes", "sethome", "delhome");
        if (!blocked.contains(root)) return;
        event.setCancelled(true);
        player.sendMessage(color("&c/" + root + " ist während eines Kampfes gesperrt."));
    }

    @EventHandler
    public void onGlobalChat(AsyncPlayerChatEvent event) {
        event.setCancelled(true);
        Player sender = event.getPlayer();
        String message = event.getMessage();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (sender.isOnline() && plugin.networkSyncManager() != null)
                plugin.networkSyncManager().publishGlobalChat(sender, message);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID leaving = event.getPlayer().getUniqueId();
        incomingRequests.remove(leaving);
        incomingRequests.values().forEach(requests -> requests.remove(leaving));
        incomingRequests.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    private ItemStack menuItem(Material material, String name, String action) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        return item;
    }

    private String pretty(String id) {
        String lower = id.toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] parts = lower.split(" ");
        StringBuilder result = new StringBuilder();
        for (String part : parts) {
            if (result.length() > 0) result.append(' ');
            if (!part.isEmpty()) result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return result.toString();
    }

    private String title(String text) { return color(text); }
    private String color(String text) { return ChatColor.translateAlternateColorCodes('&', text); }

    private static final class ShopHolder implements InventoryHolder { private Inventory inventory; private int page; private String sort = "name"; private String query = ""; @Override public Inventory getInventory() { return inventory; } }
    private static final class RtpHolder implements InventoryHolder { private Inventory inventory; @Override public Inventory getInventory() { return inventory; } }
    private static final class SellHolder implements InventoryHolder { private Inventory inventory; @Override public Inventory getInventory() { return inventory; } }
    private static final class SellConfirmHolder implements InventoryHolder { private Inventory inventory; @Override public Inventory getInventory() { return inventory; } }
}
