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
            else openOrdersHome(player);
        });
    }

    private void askAuctionPrice(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage(color("&cHalte zuerst den Gegenstand in der Haupthand."));
            return;
        }
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        for (double price : new double[]{10, 25, 50, 100, 250, 500, 1000}) {
            options.add(new PopupMenuManager.MenuOption("§a" + price + " Coins", "Auktion direkt einstellen", () ->
                    createListing(player, new String[]{"sell", String.valueOf(price)})));
        }
        options.add(new PopupMenuManager.MenuOption("§eEigener Preis", "Anderen Preis eingeben", () -> {
            boolean shown = plugin.popupMenuManager().showInputDialog(player, "Auktionspreis",
                    "Lege den Preis für " + itemLabel(hand) + " fest.", "Coins", 12,
                    value -> createListing(player, new String[]{"sell", value}));
            if (!shown) {
                pendingInput.put(player.getUniqueId(), new PendingMarketInput("auction_price", null, 0));
                player.sendMessage(color("&eGib den Auktionspreis im Chat ein."));
            }
        }));
        plugin.popupMenuManager().showMenu(player, "Item versteigern", itemLabel(hand) + " · Preis auswählen", options);
    }

    private void askOrderAmount(Player player) {
        ItemStack sample = player.getInventory().getItemInMainHand();
        if (sample.getType().isAir() || !sample.getType().isItem()) {
            player.sendMessage(color("&cHalte zuerst das gewünschte Auftrags-Item (auch Custom-Items) in der Haupthand.")); return;
        }
        sample = sample.clone(); sample.setAmount(1);
        ItemStack selectedItem = sample;
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        for (int amount : new int[]{1, 16, 32, 64, 128, 256, 512, 1024, 2304}) {
            options.add(new PopupMenuManager.MenuOption("§a" + amount + " Stück",
                    "Auftrag für " + amount + "× " + itemLabel(selectedItem) + " erstellen",
                    () -> askOrderReward(player, selectedItem, amount)));
        }
        options.add(new PopupMenuManager.MenuOption("§eCustom",
                "Eigene Menge von 1 bis 2304 eingeben",
                () -> {
                    boolean shown = plugin.popupMenuManager().showInputDialog(player, "Eigene Menge",
                            "Wie viele " + itemLabel(selectedItem) + "? (1–2304)", "Menge", 4,
                            value -> {
                                int amount;
                                try { amount = Integer.parseInt(value); }
                                catch (NumberFormatException exception) {
                                    player.sendMessage(color("&cBitte gib eine gültige ganze Zahl ein.")); return;
                                }
                                if (amount < 1 || amount > 2304) {
                                    player.sendMessage(color("&cErlaubt sind 1 bis 2304 Items.")); return;
                                }
                                askOrderReward(player, selectedItem, amount);
                            });
                    if (!shown) {
                        pendingInput.put(player.getUniqueId(), new PendingMarketInput("order_amount", selectedItem, 0));
                        player.sendMessage(color("&eEigene Menge (1–2304) eingeben; Abbrechen mit &cabbrechen&e."));
                    }
                }));
        plugin.popupMenuManager().showMenu(player, "Auftragsmenge",
                itemLabel(selectedItem) + " · Menge per Klick auswählen", options);
    }

    private void askOrderReward(Player player, ItemStack item, int amount) {
        boolean shown = plugin.popupMenuManager().showInputDialog(player, "Stückpreis",
                amount + "× " + itemLabel(item) + " · Coins pro Stück", "Coins pro Stück", 12,
                value -> {
                    double price = parsePrice(value);
                    if (price <= 0) { player.sendMessage(color("&cDer Stückpreis muss größer als 0 sein.")); return; }
                    createOrderFromItem(player, item, amount, price);
                });
        if (!shown) {
            pendingInput.put(player.getUniqueId(), new PendingMarketInput("order_reward", item, amount));
            player.sendMessage(color("&eGib den Stückpreis ein (z. B. 1k, 1m, 1B oder 1t)."));
        }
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
            askOrderReward(player, input.item, amount);
            return;
        }
        if (input.type.equals("order_reward")) {
            double unitPrice = parsePrice(text);
            if (unitPrice <= 0) { player.sendMessage(color("&cDer Stückpreis muss größer als 0 sein.")); return; }
            createOrderFromItem(player, input.item, input.amount, unitPrice);
        }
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
        if (args.length < 4) { player.sendMessage(color("&cNutzung: /order create <Material> <Menge> <PreisProStück>")); return; }
        Material material = Material.matchMaterial(args[1]);
        int amount; double unitPrice;
        try { amount = Integer.parseInt(args[2]); unitPrice = Double.parseDouble(args[3]); }
        catch (NumberFormatException exception) { player.sendMessage(color("&cMenge oder Stückpreis ist ungültig.")); return; }
        if (material == null || !material.isItem() || material.isAir()) { player.sendMessage(color("&cUngültiges Material.")); return; }
        createOrderFromItem(player, new ItemStack(material), amount, unitPrice);
    }

    private void createOrderFromItem(Player player, ItemStack sample, int amount, double unitPrice) {
        if (sample == null || sample.getType().isAir() || amount < 1 || amount > 2304 || !Double.isFinite(unitPrice) || unitPrice <= 0) {
            player.sendMessage(color("&cItem, Menge oder Stückpreis ist ungültig.")); return;
        }
        double escrow = amount * unitPrice;
        if (!Double.isFinite(escrow) || escrow <= 0 || !plugin.economyManager().has(player.getUniqueId(), escrow)
                || !plugin.economyManager().withdraw(player.getUniqueId(), escrow)) {
            player.sendMessage(color("&cDu benötigst &e" + escrow + " Coins &cfür den Treuhandbetrag (" + amount + " × " + unitPrice + ").")); return;
        }
        ItemStack storedSample = sample.clone(); storedSample.setAmount(1);
        int id = data.getInt("nextOrderId", 1); data.set("nextOrderId", id + 1);
        String path = "orders." + id;
        data.set(path + ".owner", player.getUniqueId().toString());
        data.set(path + ".ownerName", player.getName());
        data.set(path + ".material", storedSample.getType().name());
        data.set(path + ".item", storedSample.serialize());
        data.set(path + ".amount", amount);
        data.set(path + ".unitPrice", unitPrice);
        data.set(path + ".reward", escrow);
        save();
        player.sendMessage(color("&aAuftrag &e#" + id + " &aeingestellt: &f" + amount + "x " + itemLabel(storedSample)
                + " &afür &e" + unitPrice + " Coins pro Stück &7(Gesamt: " + escrow + " Coins)."));
        showOrders(player);
    }


    private void showOrders(Player player) { openOrdersHome(player); }

    private void openOrdersHome(Player player) {
        plugin.popupMenuManager().showMenu(player,"Spieler-Aufträge","Wähle eine Aktion.",List.of(
            new PopupMenuManager.MenuOption("§aItems verkaufen","Passende Kaufaufträge finden",()->openItemBrowser(player,"sell",0,"")),
            new PopupMenuManager.MenuOption("§cAuftrag erstellen","Item auswählen und Auftrag einstellen",()->openItemBrowser(player,"create",0,"")),
            new PopupMenuManager.MenuOption("§eMeine Aufträge","Offene Aufträge verwalten",()->openMyOrders(player)),
            new PopupMenuManager.MenuOption("§7Lieferungen abholen","Erfüllte Aufträge abholen",()->claimOrderItems(player))));
    }

    private void openMyOrders(Player player) {
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        ConfigurationSection orders = data.getConfigurationSection("orders");
        if (orders != null) {
            List<String> ids = new ArrayList<>(orders.getKeys(false));
            ids.sort((left, right) -> Integer.compare(Integer.parseInt(right), Integer.parseInt(left)));
            for (String id : ids) {
                String path = "orders." + id;
                if (!data.getString(path + ".owner", "").equals(player.getUniqueId().toString())) continue;
                String item = data.getString(path + ".material", "Item");
                int amount = data.getInt(path + ".amount");
                double unit = data.getDouble(path + ".unitPrice");
                options.add(new PopupMenuManager.MenuOption("§c#" + id + " · " + amount + "× " + item,
                        unit + " Coins/Stück · Auftrag abbrechen und Guthaben zurückholen",
                        () -> {
                            cancelOrder(player, new String[]{"cancel", id});
                            openMyOrders(player);
                        }));
            }
        }
        if (options.isEmpty()) options.add(new PopupMenuManager.MenuOption("§7Keine offenen Aufträge", "Du hast derzeit keine eigenen Aufträge.", () -> {}));
        options.add(new PopupMenuManager.MenuOption("§7Zurück", "Auftragsübersicht", () -> openOrdersHome(player)));
        plugin.popupMenuManager().showMenu(player, "Meine Aufträge", "Eigene Aufträge auswählen oder abbrechen.", options);
    }

    private List<ItemStack> availableOrderItems(Player player, String mode, String query) {
        List<ItemStack> items = new ArrayList<>();
        if (mode.equals("sell")) {
            for (ItemStack stack : player.getInventory().getStorageContents()) addUniqueItem(items, stack);
        } else {
            for (Material material : Material.values()) {
                if (!material.isItem() || material.isAir()) continue;
                addUniqueItem(items, new ItemStack(material));
            }
            for (ItemStack stack : player.getInventory().getStorageContents()) {
                if (stack != null && isCustomItem(stack)) addUniqueItem(items, stack);
            }
            ConfigurationSection orders = data.getConfigurationSection("orders");
            if (orders != null) for (String id : orders.getKeys(false)) addUniqueItem(items, readItem("orders." + id + ".item"));
        }
        items.removeIf(item -> !itemLabel(item).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))
                && !item.getType().name().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)));
        items.sort(Comparator.comparing(item -> itemLabel(item).toLowerCase(Locale.ROOT)));
        return items;
    }

    private boolean isCustomItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta.hasDisplayName() || meta.hasLore() || meta.hasCustomModelData()
                || !meta.getPersistentDataContainer().getKeys().isEmpty();
    }

    private void addUniqueItem(List<ItemStack> items, ItemStack candidate) {
        if (candidate == null || candidate.getType().isAir()) return;
        ItemStack sample = candidate.clone(); sample.setAmount(1);
        for (ItemStack existing : items) if (existing.isSimilar(sample)) return;
        items.add(sample);
    }

    private void openItemBrowser(Player player,String mode,int page,String query){
        List<ItemStack> items=availableOrderItems(player,mode,query);int size=24,pages=Math.max(1,(items.size()+size-1)/size),current=Math.max(0,Math.min(page,pages-1));
        List<PopupMenuManager.MenuOption> options=new ArrayList<>();
        for(int i=current*size;i<Math.min(items.size(),(current+1)*size);i++){ItemStack sample=items.get(i).clone();sample.setAmount(1);int count=mode.equals("sell")?countExactItems(player,sample):0;
            options.add(new PopupMenuManager.MenuOption("§c"+itemLabel(sample)+(mode.equals("sell")?" §8×"+count:""),mode.equals("sell")?"Passende Kaufaufträge anzeigen":"Als Auftrags-Item auswählen",
                ()->{if(mode.equals("sell"))openMatchingOrders(player,sample,0);else askOrderAmountForItem(player,sample);}));}
        options.add(new PopupMenuManager.MenuOption("§aSuche",query.isEmpty()?"Alle Items":query,()->plugin.popupMenuManager().showInputDialog(player,"Items suchen","Optional nach Namen suchen.","Suchbegriff",48,v->openItemBrowser(player,mode,0,v==null?"":v.trim()))));
        if(current>0)options.add(new PopupMenuManager.MenuOption("§eVorherige Seite","Seite "+current,()->openItemBrowser(player,mode,current-1,query)));
        if(current+1<pages)options.add(new PopupMenuManager.MenuOption("§eNächste Seite","Seite "+(current+2),()->openItemBrowser(player,mode,current+1,query)));
        options.add(new PopupMenuManager.MenuOption("§7Zurück","Auftragsübersicht",()->openOrdersHome(player)));
        plugin.popupMenuManager().showMenu(player,mode.equals("sell")?"Items verkaufen":"Auftrag erstellen","Seite "+(current+1)+"/"+pages+" · "+items.size()+" Items",options);
    }

    private ItemStack namedItem(Material material, String name) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name)); item.setItemMeta(meta); return item;
    }

    private void openMatchingOrders(Player player,ItemStack selected,int page){
        List<String> ids=new ArrayList<>();ConfigurationSection orders=data.getConfigurationSection("orders");
        if(orders!=null)for(String id:orders.getKeys(false)){ItemStack wanted=readItem("orders."+id+".item");if(wanted==null){Material mat=Material.matchMaterial(data.getString("orders."+id+".material",""));if(mat!=null)wanted=new ItemStack(mat);}
            if(wanted!=null&&selected.isSimilar(wanted)&&!data.getString("orders."+id+".owner","").equals(player.getUniqueId().toString()))ids.add(id);}
        ids.sort(Comparator.comparingDouble((String id)->orderUnitPrice(id)).reversed());int size=24,pages=Math.max(1,(ids.size()+size-1)/size),current=Math.max(0,Math.min(page,pages-1));
        List<PopupMenuManager.MenuOption> options=new ArrayList<>();
        for(int i=current*size;i<Math.min(ids.size(),(current+1)*size);i++){String id=ids.get(i),path="orders."+id;
            options.add(new PopupMenuManager.MenuOption("§a#"+id+" · "+data.getInt(path+".amount")+"× "+itemLabel(selected),"§e"+orderUnitPrice(id)+" Coins/Stück · "+data.getString(path+".ownerName","Spieler"),()->fillOrder(player,new String[]{"fill",id})));}
        if(ids.isEmpty())options.add(new PopupMenuManager.MenuOption("§7Keine passenden Aufträge","Derzeit keine offenen Angebote.",()->{}));
        if(current>0)options.add(new PopupMenuManager.MenuOption("§eVorherige Seite","Seite "+current,()->openMatchingOrders(player,selected,current-1)));
        if(current+1<pages)options.add(new PopupMenuManager.MenuOption("§eNächste Seite","Seite "+(current+2),()->openMatchingOrders(player,selected,current+1)));
        options.add(new PopupMenuManager.MenuOption("§7Zurück","Item-Auswahl",()->openItemBrowser(player,"sell",0,"")));
        plugin.popupMenuManager().showMenu(player,"Passende Kaufaufträge",itemLabel(selected)+" · "+ids.size()+" Aufträge",options);
    }

    @EventHandler
    public void onOrdersBrowserClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof OrdersBrowserHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot()<0 || event.getRawSlot()>=54) return;
        int slot=event.getRawSlot();
        if (holder.mode.equals("home")) {
            String action=controlAction(event.getCurrentItem());
            if ("browse_sell".equals(action)) openItemBrowser(player,"sell",0,"");
            else if ("browse_create".equals(action)) openItemBrowser(player,"create",0,"");
            else if ("close".equals(action)) player.closeInventory();
            return;
        }
        if (slot>=45) {
            String action=controlAction(event.getCurrentItem());
            if ("close".equals(action)) { player.closeInventory(); return; }
            if ("home".equals(action)) { openOrdersHome(player); return; }
            if ("next".equals(action)) {
                if(holder.mode.equals("matches")) openMatchingOrders(player,holder.selected,holder.page+1);
                else openItemBrowser(player,holder.mode,holder.page+1,holder.query);
                return;
            }
            if ("search".equals(action)) {
                plugin.popupMenuManager().showInputDialog(player,"Items suchen","Suche nach Itemnamen oder Material-ID.","Suchbegriff",64,
                        value -> openItemBrowser(player,holder.mode,0,value));
                return;
            }
            if ("back_sell".equals(action)) { openItemBrowser(player,"sell",0,""); return; }
        }
        if (holder.mode.equals("matches")) {
            String id=holder.orderIds.get(slot);
            if(id!=null) fillOrder(player,new String[]{"fill",id});
            return;
        }
        ItemStack selected=holder.items.get(slot);
        if(selected==null) return;
        if(holder.mode.equals("sell")) openMatchingOrders(player,selected,0);
        else askOrderAmountForItem(player,selected);
    }

    private void askOrderAmountForItem(Player player,ItemStack selected){
        ItemStack sample=selected.clone();sample.setAmount(1);List<PopupMenuManager.MenuOption> options=new ArrayList<>();
        for(int amount:new int[]{1,16,32,64,128,256,512,1024,2304}){final int qty=amount;options.add(new PopupMenuManager.MenuOption("§c"+qty+" Stück","Menge auswählen",()->askOrderUnitPrice(player,sample,qty)));}
        plugin.popupMenuManager().showMenu(player,"Auftragsmenge",itemLabel(sample)+" · Menge auswählen",options);
    }
    private void askOrderUnitPrice(Player player,ItemStack sample,int amount){
        boolean shown=plugin.popupMenuManager().showInputDialog(player,"Stückpreis",amount+"× "+itemLabel(sample)+" · Coins pro Stück","Coins pro Stück",12,value->{double price=parsePrice(value);if(price<=0){player.sendMessage(color("&cUngültiger Stückpreis."));return;}createOrderFromItem(player,sample,amount,price);});
        if(!shown){pendingInput.put(player.getUniqueId(),new PendingMarketInput("order_reward",sample,amount));player.sendMessage(color("&eGib den Stückpreis im Chat ein."));}
    }

    private void fillOrder(Player player, String[] args) {
        if (args.length < 2) { player.sendMessage(color("&cNutzung: /order fill <ID> [Menge]")); return; }
        String path = "orders." + args[1];
        if (!data.contains(path)) { player.sendMessage(color("&cDieser Auftrag ist nicht mehr offen.")); return; }
        if (data.getString(path + ".owner", "").equals(player.getUniqueId().toString())) { player.sendMessage(color("&cDu kannst deinen eigenen Auftrag nicht erfüllen.")); return; }
        ItemStack sample = readItem(path + ".item");
        if (sample == null) {
            Material material = Material.matchMaterial(data.getString(path + ".material", ""));
            if (material == null) { player.sendMessage(color("&cDas Auftrags-Item ist ungültig.")); return; }
            sample = new ItemStack(material);
        }
        int remaining = data.getInt(path + ".amount");
        int requested = Math.min(10, remaining);
        if (args.length >= 3) {
            try { requested = Integer.parseInt(args[2]); }
            catch (NumberFormatException exception) { player.sendMessage(color("&cBitte gib eine gültige Menge ein.")); return; }
        }
        if (requested < 1 || requested > remaining || (requested % 10 != 0 && requested != remaining)) {
            player.sendMessage(color("&cDie Menge muss in 10er-Schritten sein (oder genau der verbleibende Rest: " + remaining + ").")); return;
        }
        int available = countExactItems(player, sample);
        if (available < requested) { player.sendMessage(color("&cDu hast nur " + available + " passende Items. Benötigt: " + requested + ".")); return; }
        double unitPrice = orderUnitPrice(args[1]);
        double payout = requested * unitPrice;
        UUID ownerId = UUID.fromString(data.getString(path + ".owner"));
        if (!plugin.economyManager().deposit(player.getUniqueId(), payout)) {
            player.sendMessage(color("&cDie Auszahlung ist fehlgeschlagen. Der Auftrag bleibt offen.")); return;
        }
        removeExactAmount(player, sample, requested);
        int newRemaining = remaining - requested;
        data.set(path + ".amount", newRemaining);
        data.set(path + ".reward", Math.max(0, data.getDouble(path + ".reward") - payout));
        if (newRemaining <= 0) data.set(path, null);
        save();
        player.sendMessage(color("&a" + requested + "x " + itemLabel(sample) + " geliefert: &e+" + payout + " Coins."));
        ItemStack delivery = sample.clone(); delivery.setAmount(requested);
        deliverOrderItems(ownerId, delivery, args[1]);
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) owner.sendMessage(color("&aDein Auftrag &e#" + args[1] + " &awurde teilweise erfüllt: &f" + requested
                + "x " + itemLabel(sample) + " &7(Rest: " + newRemaining + ")."));
    }

    public OrderSaleResult sellToBestOrders(Player seller, ItemStack offered, double minimumUnitPrice) {
        if (offered == null || offered.getType().isAir() || offered.getAmount() <= 0) return new OrderSaleResult(0, 0);
        ConfigurationSection orders = data.getConfigurationSection("orders");
        if (orders == null) return new OrderSaleResult(0, 0);
        List<String> candidates = new ArrayList<>(orders.getKeys(false));
        candidates.sort(Comparator.comparingDouble((String id) -> orderUnitPrice(id)).reversed());
        int remainingOffered = offered.getAmount(), sold = 0;
        double total = 0;
        for (String id : candidates) {
            if (remainingOffered <= 0) break;
            String path = "orders." + id;
            if (!data.contains(path) || data.getString(path + ".owner", "").equals(seller.getUniqueId().toString())) continue;
            ItemStack wanted = readItem(path + ".item");
            if (wanted == null) {
                Material material = Material.matchMaterial(data.getString(path + ".material", ""));
                if (material == null || material != offered.getType()) continue;
                wanted = new ItemStack(material);
            }
            if (!offered.isSimilar(wanted)) continue;
            double unitPrice = orderUnitPrice(id);
            if (unitPrice <= minimumUnitPrice) continue;
            int orderRemaining = data.getInt(path + ".amount");
            int take = Math.min(remainingOffered, orderRemaining);
            if (take <= 0) continue;
            double payout = take * unitPrice;
            if (!plugin.economyManager().deposit(seller.getUniqueId(), payout)) continue;
            UUID ownerId = UUID.fromString(data.getString(path + ".owner"));
            data.set(path + ".amount", orderRemaining - take);
            data.set(path + ".reward", Math.max(0, data.getDouble(path + ".reward") - payout));
            if (orderRemaining - take <= 0) data.set(path, null);
            ItemStack delivery = wanted.clone(); delivery.setAmount(take);
            deliverOrderItems(ownerId, delivery, id);
            Player owner = Bukkit.getPlayer(ownerId);
            if (owner != null) owner.sendMessage(color("&aDein Auftrag &e#" + id + " &awurde durch /sell mit " + take + "x " + itemLabel(wanted) + " teilweise erfüllt."));
            remainingOffered -= take; sold += take; total += payout;
        }
        if (sold > 0) save();
        return new OrderSaleResult(sold, total);
    }

    public record OrderSaleResult(int amount, double total) {}

    private double orderUnitPrice(String id) {
        String path = "orders." + id;
        double unit = data.getDouble(path + ".unitPrice", -1);
        if (unit > 0) return unit;
        int amount = Math.max(1, data.getInt(path + ".amount", 1));
        return data.getDouble(path + ".reward", 0) / amount;
    }

    private int countExactItems(Player player, ItemStack sample) {
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) if (item != null && item.isSimilar(sample)) count += item.getAmount();
        return count;
    }

    private void removeExactAmount(Player player, ItemStack sample, int amount) {
        for (int slot = 0; slot < player.getInventory().getStorageContents().length && amount > 0; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || !item.isSimilar(sample)) continue;
            int taken = Math.min(amount, item.getAmount());
            item.setAmount(item.getAmount() - taken);
            if (item.getAmount() <= 0) player.getInventory().setItem(slot, null);
            amount -= taken;
        }
    }

    private void deliverOrderItems(UUID ownerId, ItemStack delivery, String orderId) {
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) {
            Map<Integer, ItemStack> leftovers = owner.getInventory().addItem(delivery.clone());
            if (!leftovers.isEmpty()) {
                for (ItemStack leftover : leftovers.values()) savePendingDelivery(ownerId, leftover);
                owner.sendMessage(color("&eDein Inventar war teilweise voll. Restliche Items: &f/order claim"));
            }
        } else savePendingDelivery(ownerId, delivery.clone());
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

    private String itemLabel(ItemStack item) {
        if (item == null) return "Unbekannt";
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) return ChatColor.stripColor(item.getItemMeta().getDisplayName());
        return item.getType().name();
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
        java.math.BigDecimal parsed = MoneyAmountParser.parse(raw);
        if (parsed == null) return -1;
        double value = parsed.doubleValue();
        return Double.isFinite(value) ? value : -1;
    }

    private void save() {
        try { data.save(file); }
        catch (IOException exception) { plugin.getLogger().severe("Konnte market.yml nicht speichern: " + exception.getMessage()); }
    }

    private void help(Player player) {
        player.sendMessage(color("&6Auktionshaus: &f/ah, /ah sell <Preis>, /ah cancel <ID>"));
        player.sendMessage(color("&6Aufträge: &f/orders, /order create <Material> <Menge> <PreisProStück>, /order fill|cancel <ID>"));
    }

    private String color(String message) { return ChatColor.translateAlternateColorCodes('&', message); }

    private record PendingMarketInput(String type, ItemStack item, int amount) {}

    private static final class AuctionHolder implements InventoryHolder {
        private Inventory inventory; private int page; private String sort = "newest"; private String query = "";
        private final Map<Integer, String> listings = new HashMap<>();
        @Override public Inventory getInventory() { return inventory; }
    }
    private static final class OrdersBrowserHolder implements InventoryHolder {
        private final String mode; private Inventory inventory; private int page; private String query = "";
        private ItemStack selected;
        private final Map<Integer, ItemStack> items = new HashMap<>();
        private final Map<Integer, String> orderIds = new HashMap<>();
        private OrdersBrowserHolder(String mode) { this.mode = mode; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
