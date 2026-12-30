package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;

public final class MarketManager implements CommandExecutor, Listener {
    private final ServerToolkit plugin;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, String> pendingSearch = new ConcurrentHashMap<>();
    private final Map<UUID, PendingMarketInput> pendingInput = new ConcurrentHashMap<>();

    public MarketManager(ServerToolkit plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), plugin.isLifestealMode() ? "market-lifesteal.yml" : "market.yml");
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            try { file.createNewFile(); } catch (IOException exception) {
                plugin.getLogger().severe("Konnte market.yml nicht erstellen: " + exception.getMessage());
            }
        }
        this.data = YamlConfiguration.loadConfiguration(file);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Dieser Befehl ist nur im Spiel verfügbar.");
            return true;
        }
        if (label.equalsIgnoreCase("ah")) {
            if (args.length == 0) openAuctionHouse(player);
            else if (args[0].equalsIgnoreCase("sell")) {
                if (args.length < 2) askAuctionPrice(player);
                else createListing(player, args);
            }
            else if (args[0].equalsIgnoreCase("cancel")) cancelListing(player, args);
            else help(player);
            return true;
        }
        if (label.equalsIgnoreCase("orders")) {
            showOrders(player);
            return true;
        }
        if (args.length == 0) {
            showOrders(player);
        } else if (args[0].equalsIgnoreCase("create")) {
            if (args.length < 4) askOrderAmount(player);
            else createOrder(player, args);
        }
        else if (args[0].equalsIgnoreCase("fill")) fillOrder(player, args);
        else if (args[0].equalsIgnoreCase("cancel")) cancelOrder(player, args);
        else if (args[0].equalsIgnoreCase("claim")) claimOrderItems(player);
        else player.sendMessage(color("&6Nutze &f/orders &6oder &f/order claim &6für gelieferte Items."));
        return true;
    }

    private void createListing(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(color("&cNutzung: /ah sell <Preis>"));
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage(color("&cHalte den Gegenstand in der Haupthand."));
            return;
        }
        double price = parsePrice(args[1]);
        if (price <= 0) {
            player.sendMessage(color("&cDer Preis muss größer als 0 sein."));
            return;
        }
        int id = data.getInt("nextAuctionId", 1);
        data.set("nextAuctionId", id + 1);
        String path = "auctions." + id;
        data.set(path + ".seller", player.getUniqueId().toString());
        data.set(path + ".sellerName", player.getName());
        data.set(path + ".price", price);
        data.set(path + ".item", hand.serialize());
        player.getInventory().setItemInMainHand(null);
        save();
        player.sendMessage(color("&aAuktion &e#" + id + " &awurde für &e" + price + " &aCoins eingestellt."));
        openAuctionHouse(player);
    }

    private void openAuctionHouse(Player player) { openAuctionHouse(player, 0, "newest", ""); }

    private void openAuctionHouse(Player player, int page, String sort, String query) {
        ConfigurationSection auctions = data.getConfigurationSection("auctions");
        List<String> ids = new ArrayList<>();
        if (auctions != null) for (String id : auctions.getKeys(false)) {
            String path = "auctions." + id;
            ItemStack item = readItem(path + ".item");
            if (item == null) continue;
            String seller = data.getString(path + ".sellerName", "Unbekannt");
            String searchable = (item.getType().name() + " " + seller + " " + id).toLowerCase(Locale.ROOT);
            if (searchable.contains(query.toLowerCase(Locale.ROOT))) ids.add(id);
        }
        Comparator<String> comparator = switch (sort) {
            case "price_low" -> Comparator.comparingDouble(id -> data.getDouble("auctions." + id + ".price"));
            case "price_high" -> Comparator.comparingDouble((String id) -> data.getDouble("auctions." + id + ".price")).reversed();
            case "name" -> Comparator.comparing(id -> readItem("auctions." + id + ".item").getType().name());
            default -> Comparator.comparingInt(this::parseAuctionId).reversed();
        };
        ids.sort(comparator);
        int pageSize = 12;
        int pages = Math.max(1, (ids.size() + pageSize - 1) / pageSize);
        int currentPage = Math.max(0, Math.min(page, pages - 1));
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        int start = currentPage * pageSize;
        for (int index = start; index < Math.min(ids.size(), start + pageSize); index++) {
            String id = ids.get(index);
            String path = "auctions." + id;
            ItemStack item = readItem(path + ".item");
            if (item == null) continue;
            String seller = data.getString(path + ".sellerName", "Unbekannt");
            double price = data.getDouble(path + ".price");
            String itemName = item.getAmount() + "x " + item.getType().name();
            options.add(new PopupMenuManager.MenuOption(
                    "§e#" + id + " §f" + itemName + " §a" + price + " Coins",
                    "Verkäufer: " + seller + " · Kaufen auswählen",
                    () -> buyListing(player, id)));
        }
        if (ids.isEmpty()) options.add(new PopupMenuManager.MenuOption("§7Keine Auktionen", "Derzeit gibt es keine passenden Angebote.", () -> {}));
        options.add(new PopupMenuManager.MenuOption("§aEigenes Item verkaufen", "Ein Item in deiner Haupthand einstellen.", () -> askAuctionPrice(player)));
        options.add(new PopupMenuManager.MenuOption("§bSortierung: " + sortLabel(sort), "Sortierung wechseln.", () -> openAuctionHouse(player, 0, nextSort(sort), query)));
        options.add(new PopupMenuManager.MenuOption("§bSuche: " + (query.isEmpty() ? "Alle" : query), "Angebote nach Item, Verkäufer oder ID filtern.", () -> askSearch(player, "ah")));
        if (currentPage > 0) options.add(new PopupMenuManager.MenuOption("§eVorherige Seite", "Seite " + currentPage, () -> openAuctionHouse(player, currentPage - 1, sort, query)));
        if (currentPage + 1 < pages) options.add(new PopupMenuManager.MenuOption("§eNächste Seite", "Seite " + (currentPage + 2) + " von " + pages, () -> openAuctionHouse(player, currentPage + 1, sort, query)));
        options.add(new PopupMenuManager.MenuOption("§cSchließen", "Auktionshaus schließen.", () -> {}));
        plugin.popupMenuManager().showMenu(player, "§8AllInOne §c» §fAuktionshaus",
                "§7Angebote: " + ids.size() + " · Seite " + (currentPage + 1) + "/" + pages
                        + "\\n§8Wähle ein Angebot zum Kaufen oder nutze die Aktionen.", options);
    }

    private void addControl(Inventory inv, int slot, Material material, String name, String action) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name)); meta.getPersistentDataContainer().set(new org.bukkit.NamespacedKey(plugin, "market_action"), org.bukkit.persistence.PersistentDataType.STRING, action);
        item.setItemMeta(meta); inv.setItem(slot, item);
    }
    private String sortLabel(String sort) {
        return switch (sort) { case "price_low" -> "Preis aufsteigend"; case "price_high" -> "Preis absteigend"; case "name" -> "Name"; default -> "Neueste"; };
    }
    private String nextSort(String sort) {
        return switch (sort) { case "newest" -> "price_low"; case "price_low" -> "price_high"; case "price_high" -> "name"; default -> "newest"; };
    }
    private void askSearch(Player player, String kind) {
        pendingSearch.put(player.getUniqueId(), kind);
        player.closeInventory();
        player.sendMessage(color("&eSchreibe deinen Suchbegriff in den Chat. &7Schreibe &cabbrechen &7zum Abbrechen."));
    }
    @EventHandler
    public void onSearchChat(AsyncPlayerChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PendingMarketInput input = pendingInput.remove(uuid);
        String kind = pendingSearch.remove(uuid);
        if (input == null && kind == null) return;
        event.setCancelled(true);
        String text = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = event.getPlayer();
            if (!player.isOnline()) return;
            if (text.equalsIgnoreCase("abbrechen")) {
                player.sendMessage(color("&7Eingabe abgebrochen."));
                if (input != null && input.type.equals("auction_price")) openAuctionHouse(player);
                else if (input != null) showOrders(player);
                else if ("ah".equals(kind)) openAuctionHouse(player);
                else showOrders(player);
                return;
            }
            if (input != null) {
                handleMarketInput(player, input, text);
                return;
            }
            String query = text;
            if ("ah".equals(kind)) openAuctionHouse(player, 0, "newest", query);
            else showOrders(player, 0, "newest", query);
        });
    }

    private void askAuctionPrice(Player player) {
        if (player.getInventory().getItemInMainHand().getType().isAir()) {
            player.sendMessage(color("&cHalte zuerst den Gegenstand in der Haupthand."));
            return;
        }
        pendingInput.put(player.getUniqueId(), new PendingMarketInput("auction_price", null, 0));
        player.closeInventory();
        player.sendMessage(color("&eWelchen Preis soll deine Auktion haben? Gib den Preis im Chat ein."));
        player.sendMessage(color("&7Abbrechen mit &cabbrechen&7."));
    }

    private void askOrderAmount(Player player) {
        Material material = player.getInventory().getItemInMainHand().getType();
        if (material.isAir() || !material.isItem()) {
            player.sendMessage(color("&cHalte zuerst das gewünschte Auftrags-Item in der Haupthand."));
            return;
        }
        pendingInput.put(player.getUniqueId(), new PendingMarketInput("order_amount", material, 0));
        player.closeInventory();
        player.sendMessage(color("&eWie viele &f" + material.name() + " &esoll der Auftrag enthalten? (1–2304)"));
        player.sendMessage(color("&7Abbrechen mit &cabbrechen&7."));
    }

    private void handleMarketInput(Player player, PendingMarketInput input, String text) {
        if (input.type.equals("auction_price")) {
            createListing(player, new String[]{"sell", text});
            return;
        }
        if (input.type.equals("order_amount")) {
            int amount;
            try { amount = Integer.parseInt(text); }
            catch (NumberFormatException exception) {
                player.sendMessage(color("&cBitte gib eine gültige ganze Zahl ein."));
                pendingInput.put(player.getUniqueId(), input);
                return;
            }
            if (amount < 1 || amount > 2304) {
                player.sendMessage(color("&cErlaubt sind 1 bis 2304 Items."));
                pendingInput.put(player.getUniqueId(), input);
                return;
            }
            pendingInput.put(player.getUniqueId(), new PendingMarketInput("order_reward", input.material, amount));
            player.sendMessage(color("&eWie viele Coins möchtest du als Belohnung anbieten?"));
            return;
        }
        if (input.type.equals("order_reward")) {
            createOrder(player, new String[]{"create", input.material.name(), String.valueOf(input.amount), text});
        }
    }

    @EventHandler
    public void onOrdersClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof OrdersHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0 || event.getRawSlot() >= top.getSize()) return;
        if (event.getRawSlot() >= 45) {
            String action = controlAction(event.getCurrentItem());
            if ("page_prev".equals(action)) showOrders(player, Math.max(0, holder.page - 1), holder.sort, holder.query);
            else if ("page_next".equals(action)) showOrders(player, holder.page + 1, holder.sort, holder.query);
            else if ("sort".equals(action)) showOrders(player, 0, nextSort(holder.sort), holder.query);
            else if ("search".equals(action)) askSearch(player, "orders");
            else if ("create_order".equals(action)) askOrderAmount(player);
            return;
        }
        String id = holder.orders.get(event.getRawSlot());
        if (id != null) fillOrder(player, new String[]{"fill", id});
    }

    private String controlAction(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return "";
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(
                new org.bukkit.NamespacedKey(plugin, "market_action"),
                org.bukkit.persistence.PersistentDataType.STRING, "");
    }

    private int parseAuctionId(String value) {
        try { return Integer.parseInt(value); } catch (NumberFormatException ignored) { return -1; }
    }

    @EventHandler
    public void onAuctionClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof AuctionHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0
                || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        if (event.getRawSlot() >= 45) {
            String action = controlAction(event.getCurrentItem());
            if ("page_prev".equals(action)) openAuctionHouse(player, Math.max(0, holder.page - 1), holder.sort, holder.query);
            else if ("page_next".equals(action)) openAuctionHouse(player, holder.page + 1, holder.sort, holder.query);
            else if ("sort".equals(action)) openAuctionHouse(player, 0, nextSort(holder.sort), holder.query);
            else if ("search".equals(action)) askSearch(player, "ah");
            else if ("sell".equals(action)) askAuctionPrice(player);
            return;
        }
        String id = holder.listings.get(event.getRawSlot());
        if (id != null) buyListing(player, id);
    }

    private void buyListing(Player buyer, String id) {
        String path = "auctions." + id;
        if (!data.contains(path)) {
            buyer.sendMessage(color("&cDiese Auktion ist nicht mehr verfügbar."));
            openAuctionHouse(buyer);
            return;
        }
        UUID sellerId = UUID.fromString(data.getString(path + ".seller"));
        if (sellerId.equals(buyer.getUniqueId())) {
            buyer.sendMessage(color("&cDu kannst deine eigene Auktion nicht kaufen."));
            return;
        }
        ItemStack item = readItem(path + ".item");
        if (item == null) {
            buyer.sendMessage(color("&cDer Gegenstand konnte nicht geladen werden."));
            return;
        }
        double price = data.getDouble(path + ".price");
        if (buyer.getInventory().firstEmpty() < 0) {
            buyer.sendMessage(color("&cDein Inventar ist voll."));
            return;
        }
        if (!plugin.economyManager().has(buyer.getUniqueId(), price) || !plugin.economyManager().withdraw(buyer.getUniqueId(), price)) {
            buyer.sendMessage(color("&cDu hast nicht genug Coins."));
            return;
        }
        Map<Integer, ItemStack> leftovers = buyer.getInventory().addItem(item);
        if (!leftovers.isEmpty()) {
            removeExactItem(buyer, item);
            plugin.economyManager().deposit(buyer.getUniqueId(), price);
            buyer.sendMessage(color("&cDein Inventar ist voll; der Kauf wurde abgebrochen."));
            return;
        }
        if (!plugin.economyManager().deposit(sellerId, price)) {
            removeExactItem(buyer, item);
            plugin.economyManager().deposit(buyer.getUniqueId(), price);
            buyer.sendMessage(color("&cDie Auszahlung an den Verkäufer ist fehlgeschlagen; der Kauf wurde zurückgerollt."));
            return;
        }
        String sellerName = data.getString(path + ".sellerName", "Spieler");
        data.set(path, null);
        save();
        buyer.sendMessage(color("&aGekauft: &f" + item.getType().name() + " &afür &e" + price + " Coins."));
        Player seller = Bukkit.getPlayer(sellerId);
        if (seller != null) seller.sendMessage(color("&aDeine Auktion &e#" + id + " &awurde von &f" + buyer.getName() + " &agekauft."));
        openAuctionHouse(buyer);
    }

    private void cancelListing(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(color("&cNutzung: /ah cancel <ID>"));
            return;
        }
        String path = "auctions." + args[1];
        if (!data.contains(path) || !data.getString(path + ".seller", "").equals(player.getUniqueId().toString())) {
            player.sendMessage(color("&cDiese Auktion gehört dir nicht oder existiert nicht."));
            return;
        }
        ItemStack item = readItem(path + ".item");
        if (item != null) {
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
            for (ItemStack leftover : leftovers.values()) player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
        data.set(path, null);
        save();
        player.sendMessage(color("&aAuktion abgebrochen und Gegenstand zurückgegeben."));
    }

    private void createOrder(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage(color("&cNutzung: /order create <Material> <Menge> <Belohnung>"));
            return;
        }
        Material material = Material.matchMaterial(args[1]);
        int amount;
        double reward;
        try { amount = Integer.parseInt(args[2]); reward = Double.parseDouble(args[3]); }
        catch (NumberFormatException exception) { player.sendMessage(color("&cMenge oder Belohnung ist ungültig.")); return; }
        if (material == null || !material.isItem() || material.isAir() || amount < 1 || amount > 2304 || !Double.isFinite(reward) || reward <= 0) {
            player.sendMessage(color("&cMaterial, Menge oder Belohnung ist ungültig."));
            return;
        }
        if (!plugin.economyManager().has(player.getUniqueId(), reward) || !plugin.economyManager().withdraw(player.getUniqueId(), reward)) {
            player.sendMessage(color("&cDu hast nicht genug Coins für den Treuhandbetrag."));
            return;
        }
        int id = data.getInt("nextOrderId", 1);
        data.set("nextOrderId", id + 1);
        String path = "orders." + id;
        data.set(path + ".owner", player.getUniqueId().toString());
        data.set(path + ".ownerName", player.getName());
        data.set(path + ".material", material.name());
        data.set(path + ".amount", amount);
        data.set(path + ".reward", reward);
        save();
        player.sendMessage(color("&aAuftrag &e#" + id + " &aeingestellt: &f" + amount + "x " + material.name() + " &afür &e" + reward + " Coins."));
        showOrders(player);
    }

    private void showOrders(Player player) { showOrders(player, 0, "newest", ""); }

    private void showOrders(Player player, int page, String sort, String query) {
        ConfigurationSection orders = data.getConfigurationSection("orders");
        List<String> ids = new ArrayList<>();
        if (orders != null) for (String id : orders.getKeys(false)) {
            String path = "orders." + id;
            String materialName = data.getString(path + ".material", "STONE");
            String owner = data.getString(path + ".ownerName", "Spieler");
            if ((materialName + " " + owner + " " + id).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) ids.add(id);
        }
        Comparator<String> comparator = switch (sort) {
            case "price_low" -> Comparator.comparingDouble(id -> data.getDouble("orders." + id + ".reward"));
            case "price_high" -> Comparator.comparingDouble((String id) -> data.getDouble("orders." + id + ".reward")).reversed();
            case "name" -> Comparator.comparing(id -> data.getString("orders." + id + ".material", ""));
            default -> Comparator.comparingInt(this::parseAuctionId).reversed();
        };
        ids.sort(comparator);
        int pageSize = 12;
        int pages = Math.max(1, (ids.size() + pageSize - 1) / pageSize);
        int currentPage = Math.max(0, Math.min(page, pages - 1));
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        int start = currentPage * pageSize;
        for (int index = start; index < Math.min(ids.size(), start + pageSize); index++) {
            String id = ids.get(index);
            String path = "orders." + id;
            String owner = data.getString(path + ".ownerName", "Spieler");
            String material = data.getString(path + ".material", "STONE");
            int amount = data.getInt(path + ".amount");
            double reward = data.getDouble(path + ".reward");
            options.add(new PopupMenuManager.MenuOption(
                    "§e#" + id + " §f" + amount + "x " + material + " §a" + reward + " Coins",
                    "Auftrag von " + owner + " · Zum Erfüllen auswählen",
                    () -> fillOrder(player, new String[]{"fill", id})));
        }
        if (ids.isEmpty()) options.add(new PopupMenuManager.MenuOption("§7Keine Aufträge", "Derzeit gibt es keine passenden Spieler-Aufträge.", () -> {}));
        options.add(new PopupMenuManager.MenuOption("§aNeuen Auftrag erstellen", "Material, Menge und Belohnung festlegen.", () -> askOrderAmount(player)));
        options.add(new PopupMenuManager.MenuOption("§bSortierung: " + sortLabel(sort), "Sortierung wechseln.", () -> showOrders(player, 0, nextSort(sort), query)));
        options.add(new PopupMenuManager.MenuOption("§bSuche: " + (query.isEmpty() ? "Alle" : query), "Aufträge nach Material, Spieler oder ID filtern.", () -> askSearch(player, "orders")));
        if (currentPage > 0) options.add(new PopupMenuManager.MenuOption("§eVorherige Seite", "Seite " + currentPage, () -> showOrders(player, currentPage - 1, sort, query)));
        if (currentPage + 1 < pages) options.add(new PopupMenuManager.MenuOption("§eNächste Seite", "Seite " + (currentPage + 2) + " von " + pages, () -> showOrders(player, currentPage + 1, sort, query)));
        options.add(new PopupMenuManager.MenuOption("§cSchließen", "Auftragsmenü schließen.", () -> {}));
        plugin.popupMenuManager().showMenu(player, "§8AllInOne §c» §fSpieler-Aufträge",
                "§7Offene Aufträge: " + ids.size() + " · Seite " + (currentPage + 1) + "/" + pages
                        + "\\n§8Wähle einen Auftrag oder eine Aktion.", options);
    }

    private void fillOrder(Player player, String[] args) {
        if (args.length < 2) { player.sendMessage(color("&cNutzung: /order fill <ID>")); return; }
        String path = "orders." + args[1];
        if (!data.contains(path)) { player.sendMessage(color("&cDieser Auftrag ist nicht mehr offen.")); return; }
        if (data.getString(path + ".owner", "").equals(player.getUniqueId().toString())) {
            player.sendMessage(color("&cDu kannst deinen eigenen Auftrag nicht erfüllen."));
            return;
        }
        Material material = Material.matchMaterial(data.getString(path + ".material", ""));
        int amount = data.getInt(path + ".amount");
        if (material == null || countItems(player, material) < amount) {
            player.sendMessage(color("&cDu hast nicht genug Gegenstände für diesen Auftrag."));
            return;
        }
        UUID ownerId = UUID.fromString(data.getString(path + ".owner"));
        double reward = data.getDouble(path + ".reward");
        if (!plugin.economyManager().deposit(player.getUniqueId(), reward)) {
            player.sendMessage(color("&cDie Auszahlung ist fehlgeschlagen. Der Auftrag bleibt offen."));
            return;
        }
        removeItems(player, material, amount);
        data.set(path, null);
        save();
        player.sendMessage(color("&aAuftrag erfüllt: &e" + reward + " Coins &awurden gutgeschrieben."));
        deliverOrderItems(ownerId, material, amount, args[1]);
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) owner.sendMessage(color("&aDein Auftrag wurde von &f" + player.getName() + " &aerfüllt. Die Items wurden dir geliefert."));

    }


    private void deliverOrderItems(UUID ownerId, Material material, int amount, String orderId) {
        ItemStack delivery = new ItemStack(material, amount);
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) {
            Map<Integer, ItemStack> leftovers = owner.getInventory().addItem(delivery);
            if (!leftovers.isEmpty()) {
                for (ItemStack leftover : leftovers.values()) savePendingDelivery(ownerId, leftover);
                owner.sendMessage(color("&eDein Inventar war teilweise voll. Restliche Items: &f/order claim"));
            }
        } else {
            savePendingDelivery(ownerId, delivery);
        }
        save();
    }

    private void savePendingDelivery(UUID ownerId, ItemStack item) {
        ConfigurationSection pending = data.getConfigurationSection("pendingOrderItems." + ownerId);
        if (pending == null) pending = data.createSection("pendingOrderItems." + ownerId);
        int next = 1;
        while (pending.contains(String.valueOf(next))) next++;
        pending.set(String.valueOf(next), item.clone());
    }

    private void claimOrderItems(Player player) {
        String path = "pendingOrderItems." + player.getUniqueId();
        ConfigurationSection pending = data.getConfigurationSection(path);
        if (pending == null || pending.getKeys(false).isEmpty()) {
            player.sendMessage(color("&7Du hast keine ausstehenden Lieferungen."));
            return;
        }
        int delivered = 0;
        for (String key : new ArrayList<>(pending.getKeys(false))) {
            Object stored = pending.get(key);
            if (!(stored instanceof ItemStack item) || item.getType().isAir()) {
                pending.set(key, null);
                continue;
            }
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
            if (leftovers.isEmpty()) {
                pending.set(key, null);
                delivered++;
            } else {
                boolean first = true;
                for (ItemStack leftover : leftovers.values()) {
                    if (first) {
                        pending.set(key, leftover);
                        first = false;
                    } else {
                        savePendingDelivery(player.getUniqueId(), leftover);
                    }
                }
            }
        }
        if (pending.getKeys(false).isEmpty()) data.set(path, null);
        save();
        player.sendMessage(color("&a" + delivered + " Lieferung(en) abgeholt. Freier Inventarplatz wird benötigt, um weitere Items abzuholen."));
    }

    private void cancelOrder(Player player, String[] args) {
        if (args.length < 2) { player.sendMessage(color("&cNutzung: /order cancel <ID>")); return; }
        String path = "orders." + args[1];
        if (!data.contains(path) || !data.getString(path + ".owner", "").equals(player.getUniqueId().toString())) {
            player.sendMessage(color("&cDieser Auftrag gehört dir nicht oder existiert nicht."));
            return;
        }
        if (!plugin.economyManager().deposit(player.getUniqueId(), data.getDouble(path + ".reward"))) {
            player.sendMessage(color("&cDie Erstattung ist fehlgeschlagen. Der Auftrag bleibt offen."));
            return;
        }
        data.set(path, null);
        save();
        player.sendMessage(color("&aAuftrag aufgehoben; Treuhandbetrag zurückerstattet."));
    }

    private int countItems(Player player, Material material) {
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) if (item != null && item.getType() == material) count += item.getAmount();
        return count;
    }

    private void removeItems(Player player, Material material, int amount) {
        for (int slot = 0; slot < player.getInventory().getStorageContents().length && amount > 0; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || item.getType() != material) continue;
            int taken = Math.min(amount, item.getAmount());
            item.setAmount(item.getAmount() - taken);
            if (item.getAmount() <= 0) player.getInventory().setItem(slot, null);
            amount -= taken;
        }
    }

    private void removeExactItem(Player player, ItemStack target) {
        int amount = target.getAmount();
        for (int slot = 0; slot < player.getInventory().getStorageContents().length && amount > 0; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || !item.isSimilar(target)) continue;
            int taken = Math.min(amount, item.getAmount());
            item.setAmount(item.getAmount() - taken);
            if (item.getAmount() <= 0) player.getInventory().setItem(slot, null);
            amount -= taken;
        }
    }

    private ItemStack readItem(String path) {
        Object raw = data.get(path);
        if (!(raw instanceof Map<?, ?> map)) return null;
        Map<String, Object> serialized = new HashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) if (entry.getKey() instanceof String key) serialized.put(key, entry.getValue());
        try { return ItemStack.deserialize(serialized); }
        catch (IllegalArgumentException exception) { return null; }
    }

    private double parsePrice(String raw) {
        try { double value = Double.parseDouble(raw); return Double.isFinite(value) ? value : -1; } catch (NumberFormatException ignored) { return -1; }
    }

    private void save() {
        try { data.save(file); }
        catch (IOException exception) { plugin.getLogger().severe("Konnte market.yml nicht speichern: " + exception.getMessage()); }
    }

    private void help(Player player) {
        player.sendMessage(color("&6Auktionshaus: &f/ah, /ah sell <Preis>, /ah cancel <ID>"));
        player.sendMessage(color("&6Aufträge: &f/orders, /order create <Material> <Menge> <Belohnung>, /order fill|cancel <ID>"));
    }

    private String color(String message) { return ChatColor.translateAlternateColorCodes('&', message); }

    private record PendingMarketInput(String type, Material material, int amount) {}

    private static final class AuctionHolder implements InventoryHolder {
        private Inventory inventory; private int page; private String sort = "newest"; private String query = "";
        private final Map<Integer, String> listings = new HashMap<>();
        @Override public Inventory getInventory() { return inventory; }
    }
    private static final class OrdersHolder implements InventoryHolder {
        private Inventory inventory; private int page; private String sort = "newest"; private String query = "";
        private final Map<Integer, String> orders = new HashMap<>();
        @Override public Inventory getInventory() { return inventory; }
    }
}
