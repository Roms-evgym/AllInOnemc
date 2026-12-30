package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class ChristmasItemsManager implements Listener {
    private final ServerToolkit plugin;
    private final NamespacedKey itemId;
    private static final String MENU_TITLE = "§c§lWeihnachtsitems";
    private static final String[] ITEMS = {"candy_cane", "frost_blade", "snow_globe", "gift", "holiday_hammer"};
    private static final int[] SLOTS = {10, 12, 14, 16, 22};

    public ChristmasItemsManager(ServerToolkit plugin) {
        this.plugin = plugin;
        this.itemId = new NamespacedKey(plugin, "christmas_item");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        exportEmbeddedResourcePack();
    }


    /**
     * Schreibt das im Plugin-JAR eingebettete Resource-Pack als ZIP in den Plugin-Ordner.
     * Minecraft kann Resource-Packs nur über eine HTTP(S)-URL laden; diese ZIP kann
     * anschließend über den Webspace/Host des Servers bereitgestellt werden.
     */
    private void exportEmbeddedResourcePack() {
        String[] files = {
            "pack.mcmeta",
            "assets/minecraft/models/item/candy_cane.json",
            "assets/minecraft/models/item/frost_blade.json",
            "assets/minecraft/models/item/snow_globe.json",
            "assets/minecraft/models/item/gift.json",
            "assets/minecraft/models/item/holiday_hammer.json",
            "assets/minecraft/items/blaze_rod.json",
            "assets/minecraft/items/netherite_sword.json",
            "assets/minecraft/items/snowball.json",
            "assets/minecraft/items/chest.json",
            "assets/minecraft/items/mace.json",
            "assets/minecraft/textures/item/candy_cane.png",
            "assets/minecraft/textures/item/frost_blade.png",
            "assets/minecraft/textures/item/snow_globe.png",
            "assets/minecraft/textures/item/gift.png",
            "assets/minecraft/textures/item/holiday_hammer.png",
            "assets/minecraft/models/item/baby_washing_machine.json",
            "assets/minecraft/models/item/baby_fridge.json",
            "assets/minecraft/models/item/baby_crib.json",
            "assets/minecraft/models/item/baby_bathtub.json",
            "assets/minecraft/models/item/baby_toybox.json",
            "assets/minecraft/models/item/baby_bouncer.json",
            "assets/minecraft/items/dispenser.json",
            "assets/minecraft/items/iron_block.json",
            "assets/minecraft/items/white_bed.json",
            "assets/minecraft/items/cauldron.json",
            "assets/minecraft/items/jukebox.json",
            "assets/minecraft/items/slime_block.json",
            "assets/minecraft/textures/item/baby_washing_machine.png",
            "assets/minecraft/textures/item/baby_fridge.png",
            "assets/minecraft/textures/item/baby_crib.png",
            "assets/minecraft/textures/item/baby_bathtub.png",
            "assets/minecraft/textures/item/baby_toybox.png",
            "assets/minecraft/textures/item/baby_bouncer.png",
            "assets/minecraft/textures/block/baby_washing_machine.png",
            "assets/minecraft/textures/block/baby_washing_machine_side.png",
            "assets/minecraft/textures/block/baby_washing_machine_top.png",
            "assets/minecraft/textures/block/baby_fridge.png",
            "assets/minecraft/textures/block/baby_fridge_side.png",
            "assets/minecraft/textures/block/baby_fridge_top.png",
            "assets/minecraft/textures/block/baby_crib.png",
            "assets/minecraft/textures/block/baby_crib_side.png",
            "assets/minecraft/textures/block/baby_crib_top.png",
            "assets/minecraft/textures/block/baby_bathtub.png",
            "assets/minecraft/textures/block/baby_bathtub_side.png",
            "assets/minecraft/textures/block/baby_bathtub_top.png",
            "assets/minecraft/textures/block/baby_toybox.png",
            "assets/minecraft/textures/block/baby_toybox_side.png",
            "assets/minecraft/textures/block/baby_toybox_top.png",
            "assets/minecraft/textures/block/baby_bouncer.png",
            "assets/minecraft/textures/block/baby_bouncer_side.png",
            "assets/minecraft/textures/block/baby_bouncer_top.png"
        };
        try {
            Path output = plugin.getDataFolder().toPath().resolve("christmas-resource-pack.zip");
            Files.createDirectories(output.getParent());
            try (OutputStream fileOut = Files.newOutputStream(output);
                 ZipOutputStream zip = new ZipOutputStream(fileOut)) {
                for (String relative : files) {
                    String resource = "resource-pack/" + relative;
                    try (InputStream in = plugin.getResource(resource)) {
                        if (in == null) throw new IllegalStateException("Fehlende Pack-Datei: " + resource);
                        zip.putNextEntry(new ZipEntry(relative));
                        in.transferTo(zip);
                        zip.closeEntry();
                    }
                }
            }
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(output));
            String sha1 = HexFormat.of().formatHex(digest);
            plugin.getConfig().set("resource-pack.sha1", sha1);
            plugin.saveConfig();
            plugin.getLogger().info("Weihnachts-Resource-Pack eingebettet und exportiert: " + output);
            plugin.getLogger().info("Resource-Pack SHA-1: " + sha1);
            if (plugin.getConfig().getString("resource-pack.url", "").isBlank()) {
                plugin.getLogger().warning("resource-pack.url ist noch leer. ZIP unter " + output + " auf HTTPS-Webspace hochladen und URL in config.yml eintragen.");
            }
        } catch (Exception ex) {
            plugin.getLogger().severe("Weihnachts-Resource-Pack konnte nicht exportiert werden: " + ex.getMessage());
        }
    }

    public void handle(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) openMenu(player);
            else sender.sendMessage("Nutzung: /christmasitems give <Spieler> <item|all>");
            return;
        }
        if (!sender.hasPermission("servertoolkit.christmas.admin")) {
            sender.sendMessage(color("&cDafür hast du keine Berechtigung."));
            return;
        }
        if (args.length < 2 || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage(color("&e/christmasitems give <Spieler> <candy_cane|frost_blade|snow_globe|gift|holiday_hammer|all>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(color("&cSpieler nicht online."));
            return;
        }
        String id = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "all";
        if (id.equals("all")) {
            for (String item : ITEMS) give(target, create(item));
            sender.sendMessage(color("&aWeihnachtsitems an &f" + target.getName() + " &agegeben."));
            return;
        }
        ItemStack stack = create(id);
        if (stack == null) {
            sender.sendMessage(color("&cUnbekanntes Item."));
            return;
        }
        give(target, stack);
        sender.sendMessage(color("&a" + id + " an &f" + target.getName() + " &agegeben."));
    }

    public void openMenu(Player player) {
        Inventory inventory = Bukkit.createInventory(null, 27, MENU_TITLE);
        for (int i = 0; i < ITEMS.length; i++) {
            ItemStack icon = create(ITEMS[i]);
            ItemMeta meta = icon.getItemMeta();
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add(color("&eKlicke, um dieses Item zu nehmen."));
            meta.setLore(lore);
            icon.setItemMeta(meta);
            inventory.setItem(SLOTS[i], icon);
        }
        ItemStack info = new ItemStack(Material.NETHER_STAR);
        ItemMeta infoMeta = info.getItemMeta();
        infoMeta.setDisplayName(color("&6&lWeihnachts-Sammlung"));
        infoMeta.setLore(List.of(color("&7Wähle ein Item aus."), color("&7Jeder Klick gibt dir eines.")));
        info.setItemMeta(infoMeta);
        inventory.setItem(4, info);
        player.openInventory(inventory);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(MENU_TITLE)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        int slot = event.getRawSlot();
        for (int i = 0; i < SLOTS.length; i++) {
            if (SLOTS[i] != slot) continue;
            give(player, create(ITEMS[i]));
            player.sendMessage(color("&aDu hast &f" + displayName(ITEMS[i]) + " &aerhalten."));
            return;
        }
    }

    private String displayName(String id) {
        return switch (id) {
            case "candy_cane" -> "Zuckerstange";
            case "frost_blade" -> "Frostklinge";
            case "snow_globe" -> "Schneekugel";
            case "gift" -> "Weihnachtsgeschenk";
            case "holiday_hammer" -> "Weihnachtshammer";
            default -> id;
        };
    }

    public ItemStack create(String id) {
        Material material;
        String name;
        int model;
        List<String> lore;
        switch (id) {
            case "candy_cane" -> { material = Material.BLAZE_ROD; name = "&c&lZuckerstange"; model = 9101; lore = List.of("&7Süße Festtagswaffe"); }
            case "frost_blade" -> { material = Material.NETHERITE_SWORD; name = "&b&lFrostklinge"; model = 9102; lore = List.of("&7Eiskalte Schneide"); }
            case "snow_globe" -> { material = Material.SNOWBALL; name = "&f&lSchneekugel"; model = 9103; lore = List.of("&7Ein Winterwunder in deiner Hand"); }
            case "gift" -> { material = Material.CHEST; name = "&6&lWeihnachtsgeschenk"; model = 9104; lore = List.of("&7Ein Geschenk voller Überraschungen"); }
            case "holiday_hammer" -> { material = Material.MACE; name = "&a&lWeihnachtshammer"; model = 9105; lore = List.of("&7Festtagsedition"); }
            default -> { return null; }
        }
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(color(name));
        meta.setLore(lore.stream().map(this::color).toList());
        meta.setCustomModelData(model);
        meta.getPersistentDataContainer().set(itemId, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    private void give(Player player, ItemStack stack) {
        for (ItemStack leftover : player.getInventory().addItem(stack).values())
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
    }

    public void sign(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType().isAir()) {
            player.sendMessage(color("&cHalte zuerst ein Item in deiner Haupthand."));
            return;
        }
        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.removeIf(line -> ChatColor.stripColor(line).startsWith("Signiert von:"));
        lore.removeIf(line -> ChatColor.stripColor(line).startsWith("Signiert am:"));
        lore.add(color("&8&m----------------"));
        lore.add(color("&7Signiert von: &f" + player.getName()));
        lore.add(color("&7Signiert am: &f" + new SimpleDateFormat("dd.MM.yyyy HH:mm").format(new Date())));
        lore.add(color("&8&m----------------"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        player.sendMessage(color("&aItem erfolgreich signiert."));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        String url = plugin.getConfig().getString("resource-pack.url", "").trim();
        if (url.isEmpty()) return;
        if (!url.startsWith("https://")) {
            plugin.getLogger().warning("resource-pack.url muss eine HTTPS-Adresse sein.");
            return;
        }
        String hash = plugin.getConfig().getString("resource-pack.sha1", "").trim();
        try {
            if (hash.matches("(?i)[0-9a-f]{40}")) event.getPlayer().setResourcePack(url, hash);
            else event.getPlayer().setResourcePack(url);
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Resource-Pack konnte nicht an " + event.getPlayer().getName() + " gesendet werden: " + ex.getMessage());
        }
    }

    private String color(String value) { return ChatColor.translateAlternateColorCodes('&', value); }
}