package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.key.Key;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bukkit.OfflinePlayer;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.Plugin;
import java.util.Map;
import java.util.TreeSet;

public final class UtilityManager implements CommandExecutor, Listener {
    private final ServerToolkit plugin;
    private boolean applyingRankSettingsSync;
    private final Set<java.util.UUID> godPlayers = new HashSet<>();
    private final File rankFile;
    private final YamlConfiguration rankData;
    private final NamespacedKey menuAction;
    private final java.util.Map<UUID, PermissionAttachment> rankAttachments = new java.util.HashMap<>();
    private final java.util.Map<UUID, PendingRankInput> pendingRankInputs = new java.util.HashMap<>();

    public UtilityManager(ServerToolkit plugin) {
        this.plugin = plugin;
        ensureRankDefaults();
        this.rankFile = new File(plugin.getDataFolder(), "ranks.yml");
        this.rankData = YamlConfiguration.loadConfiguration(rankFile);
        this.menuAction = new NamespacedKey(plugin, "servertoolkit_menu_action");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            // Nameplates must stay active even when the optional sidebar is disabled.
            for (Player player : Bukkit.getOnlinePlayers()) updateScoreboard(player);
        }, 20L, 100L);
    }

    private void ensureRankDefaults() {
        String[][] defaults = {
                {"owner", "Owner", "&4&lOWNER", "100", "20"}, {"admin", "Admin", "&c&lADMIN", "90", "12"},
                {"moderator", "Moderator", "&5MOD", "70", "8"}, {"helper", "Helper", "&9HELPER", "50", "5"},
                {"vip", "VIP", "&6VIP", "30", "3"}, {"member", "Spieler", "&7SPIELER", "0", "1"}
        };
        for (String[] rank : defaults) {
            String path = "ranks." + rank[0];
            if (!plugin.getConfig().isConfigurationSection(path)) {
                plugin.getConfig().set(path + ".display", rank[1]);
                plugin.getConfig().set(path + ".prefix", rank[2]);
                plugin.getConfig().set(path + ".weight", Integer.parseInt(rank[3]));
            }
            if (!plugin.getConfig().contains(path + ".max-homes")) plugin.getConfig().set(path + ".max-homes", Integer.parseInt(rank[4]));
        }
        if (!plugin.getConfig().contains("scoreboard.enabled")) plugin.getConfig().set("scoreboard.enabled", true);
        if (!plugin.getConfig().contains("scoreboard.title")) plugin.getConfig().set("scoreboard.title", "&6&l✦ AllInOneMC ✦");
        if (!plugin.getConfig().contains("scoreboard.logo-text")) plugin.getConfig().set("scoreboard.logo-text", "&6&l✦ A L L I N O N E M C ✦");
        plugin.getConfig().addDefault("voice-menu.title", "&8Simple Voice Chat");
        plugin.getConfig().addDefault("voice-menu.accent", "&b");
        plugin.getConfig().options().copyDefaults(true);
        plugin.saveConfig(); publishRankSettings();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = label.toLowerCase(Locale.ROOT);
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Dieser Befehl ist nur im Spiel verfügbar.");
            return true;
        }
        switch (name) {
            case "fly" -> toggleFly(player, args);
            case "god" -> toggleGod(player, args);
            case "invsee" -> openInventory(player, args, false);
            case "echest" -> openEnderChest(player, args, false);
            case "ecsee" -> openEnderChest(player, args, true);
            case "trash" -> openTrash(player);
            case "ranks" -> showRanks(player, args);
            case "rank" -> rankCommand(player, args);
            case "voice" -> handleVoice(player, args);
            default -> { return false; }
        }
        return true;
    }

    private void toggleFly(Player sender, String[] args) {
        Player target = targetOrSelf(sender, args);
        if (target == null) return;
        if (target.equals(sender)) {
            if (!sender.hasPermission("servertoolkit.fly") && !sender.isOp()) {
                sender.sendMessage(color("&cDu hast keine Fly-Berechtigung."));
                return;
            }
        } else if (!sender.hasPermission("servertoolkit.fly.others") && !sender.isOp()) {
            sender.sendMessage(color("&cDu darfst Fly nicht für andere Spieler ändern."));
            return;
        }
        boolean enable = !target.getAllowFlight();
        target.setAllowFlight(enable);
        if (!enable && target.getGameMode() == GameMode.SURVIVAL) target.setFlying(false);
        target.sendMessage(color(enable ? "&aFliegen aktiviert." : "&eFliegen deaktiviert."));
        if (!target.equals(sender)) sender.sendMessage(color("&7Fly für &f" + target.getName() + (enable ? " &aaktiviert." : " &edeaktiviert.")));
    }

    private void toggleGod(Player sender, String[] args) {
        Player target = targetOrSelf(sender, args);
        if (target == null) return;
        if (target.equals(sender)) {
            if (!sender.hasPermission("servertoolkit.god") && !sender.isOp()) {
                sender.sendMessage(color("&cDu hast keine God-Berechtigung."));
                return;
            }
        } else if (!sender.hasPermission("servertoolkit.god.others") && !sender.isOp()) {
            sender.sendMessage(color("&cDu darfst God nicht für andere Spieler ändern."));
            return;
        }
        boolean enabled;
        if (godPlayers.remove(target.getUniqueId())) enabled = false;
        else { godPlayers.add(target.getUniqueId()); enabled = true; }
        target.sendMessage(color(enabled ? "&aGod-Modus aktiviert." : "&eGod-Modus deaktiviert."));
        if (!target.equals(sender)) sender.sendMessage(color("&7God für &f" + target.getName() + (enabled ? " &aaktiviert." : " &edeaktiviert.")));
    }

    private void openInventory(Player sender, String[] args, boolean unused) {
        if (!sender.hasPermission("servertoolkit.staff") && !sender.isOp()) {
            sender.sendMessage(color("&cDafür hast du keine Rechte."));
            return;
        }
        if (args.length < 1) {
            sender.sendMessage(color("&cNutzung: /invsee <Spieler>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(color("&cDer Spieler muss online sein."));
            return;
        }
        sender.openInventory(target.getInventory());
    }

    private void openEnderChest(Player sender, String[] args, boolean other) {
        if (other && !sender.hasPermission("servertoolkit.staff") && !sender.isOp()) {
            sender.sendMessage(color("&cDafür hast du keine Rechte."));
            return;
        }
        if (!other) {
            plugin.virtualEnderChestManager().open(sender);
            return;
        }
        if (args.length < 1) {
            sender.sendMessage(color("&cNutzung: /ecsee <Spieler>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(color("&cDer Spieler muss online sein."));
            return;
        }
        sender.openInventory(target.getEnderChest());
    }

    private void openTrash(Player player) {
        if (!player.hasPermission("servertoolkit.trash.use")) {
            player.sendMessage(color("&cDu hast keine Berechtigung für /trash."));
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held == null || held.getType().isAir()) {
            player.sendMessage(color("&cHalte den Gegenstand, den du entsorgen möchtest, in deiner Haupthand."));
            return;
        }
        String itemName = held.hasItemMeta() && held.getItemMeta().hasDisplayName()
                ? ChatColor.stripColor(held.getItemMeta().getDisplayName()) : held.getType().name();
        int amount = held.getAmount();
        List<PopupMenuManager.MenuOption> options = List.of(
                new PopupMenuManager.MenuOption("§cGegenstand entsorgen",
                        amount + "x " + itemName + " endgültig löschen",
                        () -> {
                            ItemStack current = player.getInventory().getItemInMainHand();
                            if (current == null || current.getType().isAir() || current.getType() != held.getType()
                                    || current.getAmount() != amount) {
                                player.sendMessage(color("&cDeine Haupthand hat sich geändert. Bitte erneut öffnen."));
                                return;
                            }
                            player.getInventory().setItemInMainHand(null);
                            player.sendMessage(color("&7" + amount + "x " + itemName + " wurde entsorgt."));
                        }),
                new PopupMenuManager.MenuOption("Abbrechen", "Nichts wird gelöscht.", () -> {})
        );
        plugin.popupMenuManager().showMenu(player, "Papierkorb", "Möchtest du den Gegenstand wirklich entsorgen?", options);
    }

    private void showRanks(Player viewer, String[] args) {
        if (args.length == 0) { openRankMenu(viewer); return; }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        String id = rankData.getString("players." + target.getUniqueId(), "member");
        viewer.sendMessage(color("&6Rang von &e" + target.getName() + "&6: " + rankPrefix(id) + " &7(" + id + ")"));
    }

    private void rankCommand(Player player, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) { openRankMenu(player); return; }
        if (!player.hasPermission("servertoolkit.rank.manage") && !player.isOp()) {
            player.sendMessage(color("&cDafür hast du keine Rechte.")); return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                ConfigurationSectionLike section = new ConfigurationSectionLike(plugin.getConfig().getConfigurationSection("ranks"));
                player.sendMessage(color("&6Ränge: &f" + String.join(", ", section.keys())));
                player.sendMessage(color("&7Erstellen: &f/rank create <id> <prefix>"));
            }
            case "set" -> {
                if (args.length < 3) { player.sendMessage(color("&c/rank set <Spieler> <rang>")); return; }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                String id = args[2].toLowerCase(Locale.ROOT);
                if (!plugin.getConfig().isConfigurationSection("ranks." + id)) { player.sendMessage(color("&cUnbekannter Rang. /rank list")); return; }
                rankData.set("players." + target.getUniqueId(), id); saveRanks(); refreshPlayer(target.getPlayer());
                plugin.networkSyncManager().publishRank(player, target.getUniqueId(), id);
                if (target.isOnline()) plugin.networkSyncManager().publish(target.getPlayer());
                player.sendMessage(color("&aRang " + rankPrefix(id) + " &afür &f" + args[1] + " &agesetzt."));
            }
            case "remove" -> {
                if (args.length < 2) { player.sendMessage(color("&c/rank remove <Spieler>")); return; }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                rankData.set("players." + target.getUniqueId(), null); saveRanks(); refreshPlayer(target.getPlayer());
                plugin.networkSyncManager().publishRank(player, target.getUniqueId(), "member");
                if (target.isOnline()) plugin.networkSyncManager().publish(target.getPlayer());
                player.sendMessage(color("&aEigener Rang von &f" + args[1] + " &azurückgesetzt."));
            }
            case "create" -> {
                if (args.length < 3) { player.sendMessage(color("&c/rank create <id> <prefix>")); return; }
                String id = args[1].toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
                if (id.isBlank()) { player.sendMessage(color("&cDie Rang-ID darf nur a-z, 0-9, _ und - enthalten.")); return; }
                plugin.getConfig().set("ranks." + id + ".prefix", String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length)));
                plugin.getConfig().set("ranks." + id + ".display", id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1));
                plugin.saveConfig(); publishRankSettings();
                player.sendMessage(color("&aRang " + rankPrefix(id) + " &aerstellt. Vergabe: &f/rank set <Spieler> " + id));
            }
            case "perm" -> {
                if (args.length < 4) { player.sendMessage(color("&c/rank perm <rang> add|remove <permission>")); return; }
                String id = args[1].toLowerCase(Locale.ROOT), action = args[2].toLowerCase(Locale.ROOT), node = args[3].toLowerCase(Locale.ROOT);
                if (!plugin.getConfig().isConfigurationSection("ranks." + id)) { player.sendMessage(color("&cUnbekannter Rang.")); return; }
                if (!node.matches("[a-z0-9_.:-]+") || node.contains("*")) { player.sendMessage(color("&cBitte ein konkretes Recht ohne Wildcards angeben.")); return; }
                List<String> permissions = plugin.getConfig().getStringList("ranks." + id + ".permissions");
                if (action.equals("add") && !permissions.contains(node)) permissions.add(node);
                else if (action.equals("remove")) permissions.remove(node);
                else if (!action.equals("add")) { player.sendMessage(color("&cAktion muss add oder remove sein.")); return; }
                plugin.getConfig().set("ranks." + id + ".permissions", permissions); plugin.saveConfig(); publishRankSettings();
                for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(id)) refreshPlayer(online);
                player.sendMessage(color("&aRecht " + node + " für Rang " + id + " aktualisiert."));
            }
            case "color" -> {
                if (args.length < 3) { player.sendMessage(color("&c/rank color <rang> <Farbcode>")); return; }
                String id = args[1].toLowerCase(Locale.ROOT), code = args[2].toLowerCase(Locale.ROOT);
                if (!plugin.getConfig().isConfigurationSection("ranks." + id)) { player.sendMessage(color("&cUnbekannter Rang.")); return; }
                if (!code.matches("&[0-9a-fk-or]")) { player.sendMessage(color("&cFarbcode z. B. &6, &b oder &d.")); return; }
                String display = plugin.getConfig().getString("ranks." + id + ".display", id).toUpperCase(Locale.ROOT);
                plugin.getConfig().set("ranks." + id + ".prefix", code + display); plugin.saveConfig(); publishRankSettings();
                for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(id)) refreshPlayer(online);
                player.sendMessage(color("&aFarbe für Rang " + id + " aktualisiert."));
            }
            case "prefix" -> {
                if (args.length < 3) { player.sendMessage(color("&c/rank prefix <rang> <text mit &-Farbcodes>")); return; }
                String id = args[1].toLowerCase(Locale.ROOT);
                if (!plugin.getConfig().isConfigurationSection("ranks." + id)) { player.sendMessage(color("&cUnbekannter Rang.")); return; }
                String prefix = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                plugin.getConfig().set("ranks." + id + ".prefix", prefix); plugin.saveConfig(); publishRankSettings();
                for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(id)) refreshPlayer(online);
                player.sendMessage(color("&aPrefix für Rang " + id + " aktualisiert."));
            }
            case "homes" -> {
                if (args.length < 3) { player.sendMessage(color("&c/rank homes <rang> <anzahl>")); return; }
                String id = args[1].toLowerCase(Locale.ROOT);
                if (!plugin.getConfig().isConfigurationSection("ranks." + id)) { player.sendMessage(color("&cUnbekannter Rang.")); return; }
                int amount; try { amount = Integer.parseInt(args[2]); } catch (NumberFormatException ex) { player.sendMessage(color("&cAnzahl muss eine Zahl sein.")); return; }
                if (amount < 1 || amount > 100) { player.sendMessage(color("&cErlaubt sind 1 bis 100 Homes.")); return; }
                plugin.getConfig().set("ranks." + id + ".max-homes", amount); plugin.saveConfig(); publishRankSettings();
                player.sendMessage(color("&aRang " + id + " darf jetzt " + amount + " Homes setzen."));
            }
            default -> player.sendMessage(color("&e/rank gui|list|set|remove|create|perm|color|prefix|homes"));
        }
    }

    private void handleVoice(Player player, String[] args) {
        if (args.length == 0) { openVoiceMenu(player); return; }
        if (!player.hasPermission("servertoolkit.voice.manage") && !player.isOp()) {
            player.sendMessage(color("&cDafür hast du keine Rechte.")); return;
        }
        if (!args[0].equalsIgnoreCase("color") || args.length < 2 || !args[1].matches("&[0-9a-fk-or]")) {
            player.sendMessage(color("&e/voice color <Farbcode> &7(z. B. &b/voice color &d)")); return;
        }
        plugin.getConfig().set("voice-menu.accent", args[1]);
        plugin.getConfig().set("voice-menu.title", args[1] + "Simple Voice Chat");
        plugin.saveConfig(); publishRankSettings();
        player.sendMessage(color("&aVoice-Menüfarbe wurde geändert."));
    }

    private void openRankMenu(Player player) {
        if (!canManageRanks(player)) { player.sendMessage(color("&cDafür hast du keine Rechte.")); return; }
        var section = plugin.getConfig().getConfigurationSection("ranks");
        if (section == null) { player.sendMessage(color("&cEs sind keine Ränge eingerichtet.")); return; }
        List<String> ids = new ArrayList<>(section.getKeys(false));
        ids.sort(Comparator.comparingInt(id -> plugin.getConfig().getInt("ranks." + id + ".weight", 0)));
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        for (String id : ids) options.add(new PopupMenuManager.MenuOption(
                ChatColor.stripColor(rankPrefix(id)) + " " + plugin.getConfig().getString("ranks." + id + ".display", id),
                "Prefix: " + plugin.getConfig().getString("ranks." + id + ".prefix", ""),
                () -> openRankEditor(player, id)));
        options.add(new PopupMenuManager.MenuOption("+ Neuen Rang erstellen", "Neue Rang-ID im Chat eingeben",
                () -> promptRankInput(player, "newrank", "")));
        plugin.popupMenuManager().showMenu(player, "Ränge verwalten", "Wähle einen Rang.", options);
    }

    private void openRankEditor(Player player, String id) {
        if (!canManageRanks(player) || !plugin.getConfig().isConfigurationSection("ranks." + id)) return;
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        options.add(new PopupMenuManager.MenuOption("Prefix und Farbe ändern", "Neuen Prefix im Chat eingeben",
                () -> promptRankInput(player, "prefix", id)));
        options.add(new PopupMenuManager.MenuOption("Anzeigename ändern", "Neuen Namen im Chat eingeben",
                () -> promptRankInput(player, "display", id)));
        options.add(new PopupMenuManager.MenuOption("Spielern Rang geben", "Online-Spieler auswählen",
                () -> openRankAssignees(player, id)));
        int homes = plugin.getConfig().getInt("ranks." + id + ".max-homes", 1);
        options.add(new PopupMenuManager.MenuOption("Homes −", "Aktuell: " + homes, () -> {
            plugin.getConfig().set("ranks." + id + ".max-homes", Math.max(1, homes - 1));
            plugin.saveConfig(); publishRankSettings(); openRankEditor(player, id);
        }));
        options.add(new PopupMenuManager.MenuOption("Homes +", "Aktuell: " + homes, () -> {
            plugin.getConfig().set("ranks." + id + ".max-homes", Math.min(100, homes + 1));
            plugin.saveConfig(); publishRankSettings(); openRankEditor(player, id);
        }));
        int weight = plugin.getConfig().getInt("ranks." + id + ".weight", 0);
        options.add(new PopupMenuManager.MenuOption("Ranggewicht −", "Aktuell: " + weight, () -> {
            plugin.getConfig().set("ranks." + id + ".weight", Math.max(-1000, weight - 1));
            plugin.saveConfig(); publishRankSettings(); openRankEditor(player, id);
        }));
        options.add(new PopupMenuManager.MenuOption("Ranggewicht +", "Aktuell: " + weight, () -> {
            plugin.getConfig().set("ranks." + id + ".weight", Math.min(1000, weight + 1));
            plugin.saveConfig(); publishRankSettings(); openRankEditor(player, id);
        }));
        options.add(new PopupMenuManager.MenuOption("Alle Minecraft-, Paper- und Plugin-Rechte", "Alle registrierten Permission-Nodes anzeigen",
                () -> openVanillaPermissionMenu(player, id, 0)));
        options.add(new PopupMenuManager.MenuOption("Eigenes Recht hinzufügen", "Permission-Node im Chat eingeben",
                () -> promptRankInput(player, "permission", id)));
        for (String permission : rankPermissionChoices(id)) {
            boolean enabled = plugin.getConfig().getStringList("ranks." + id + ".permissions").contains(permission);
            options.add(new PopupMenuManager.MenuOption((enabled ? "§a✓ " : "§c✗ ") + permission,
                    enabled ? "Recht entfernen" : "Recht hinzufügen", () -> {
                        List<String> perms = new ArrayList<>(plugin.getConfig().getStringList("ranks." + id + ".permissions"));
                        if (!perms.remove(permission)) perms.add(permission);
                        plugin.getConfig().set("ranks." + id + ".permissions", perms); plugin.saveConfig(); publishRankSettings();
                        for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(id)) refreshPlayer(online);
                        openRankEditor(player, id);
                    }));
        }
        options.add(new PopupMenuManager.MenuOption("« Zur Rangliste", "Zurück", () -> openRankMenu(player)));
        plugin.popupMenuManager().showMenu(player, "Rang: " + id, "Bearbeite Rang, Rechte und Spieler.", options);
    }

    private void openRankAssignees(Player player, String rankId) {
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            options.add(new PopupMenuManager.MenuOption(target.getName(),
                    "Aktueller Rang: " + getRankId(target), () -> {
                        rankData.set("players." + target.getUniqueId(), rankId); saveRanks(); refreshPlayer(target);
                        plugin.networkSyncManager().publishRank(player, target.getUniqueId(), rankId);
                        plugin.networkSyncManager().publish(target);
                        player.sendMessage(color("&aRang &f" + rankId + " &aan &f" + target.getName() + " &avergeben."));
                        openRankEditor(player, rankId);
                    }));
        }
        options.add(new PopupMenuManager.MenuOption("« Zurück", "Zur Rangbearbeitung", () -> openRankEditor(player, rankId)));
        plugin.popupMenuManager().showMenu(player, "Rang vergeben: " + rankId,
                "Wähle einen Online-Spieler.", options);
    }

    private void openVanillaPermissionMenu(Player player, String id, int page) {
        if (!canManageRanks(player) || !plugin.getConfig().isConfigurationSection("ranks." + id)) return;
        List<String> nodes = collectAllPermissionNodes(id);
        int pageSize = 24;
        int maxPage = Math.max(0, (nodes.size() - 1) / pageSize);
        int currentPage = Math.max(0, Math.min(page, maxPage));
        List<String> enabled = plugin.getConfig().getStringList("ranks." + id + ".permissions");
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        for (int i = currentPage * pageSize; i < Math.min(nodes.size(), (currentPage + 1) * pageSize); i++) {
            String node = nodes.get(i);
            boolean active = enabled.contains(node);
            options.add(new PopupMenuManager.MenuOption((active ? "§a✓ " : "§c✗ ") + node,
                    active ? "Recht entfernen" : "Recht hinzufügen", () -> {
                        List<String> permissions = new ArrayList<>(plugin.getConfig().getStringList("ranks." + id + ".permissions"));
                        if (!permissions.remove(node)) permissions.add(node);
                        plugin.getConfig().set("ranks." + id + ".permissions", permissions); plugin.saveConfig(); publishRankSettings();
                        for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(id)) refreshPlayer(online);
                        openVanillaPermissionMenu(player, id, currentPage);
                    }));
        }
        if (currentPage > 0) options.add(new PopupMenuManager.MenuOption("« Vorherige Seite", "Seite " + currentPage,
                () -> openVanillaPermissionMenu(player, id, currentPage - 1)));
        if (currentPage < maxPage) options.add(new PopupMenuManager.MenuOption("Nächste Seite »", "Seite " + (currentPage + 2),
                () -> openVanillaPermissionMenu(player, id, currentPage + 1)));
        options.add(new PopupMenuManager.MenuOption("Eigenes Recht hinzufügen", "Permission-Node eingeben",
                () -> promptRankInput(player, "permission", id)));
        options.add(new PopupMenuManager.MenuOption("« Zur Rangbearbeitung", "Zurück", () -> openRankEditor(player, id)));
        plugin.popupMenuManager().showMenu(player, "Rechte " + id + " (" + (currentPage + 1) + "/" + (maxPage + 1) + ")",
                "Tippe einen Permission-Node an, um ihn umzuschalten.", options);
    }

    private List<String> collectAllPermissionNodes(String rankId) {
        Set<String> nodes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

        // Permission registry: includes nodes registered by every currently loaded plugin.
        for (Permission permission : Bukkit.getPluginManager().getPermissions()) {
            addPermissionNode(nodes, permission.getName());
        }

        // Plugin descriptors also expose declared permissions and command permission nodes,
        // including commands whose permission was not registered as a separate Permission.
        for (Plugin installed : Bukkit.getPluginManager().getPlugins()) {
            for (Permission permission : installed.getDescription().getPermissions()) {
                addPermissionNode(nodes, permission.getName());
            }
            Map<String, Map<String, Object>> commands = installed.getDescription().getCommands();
            if (commands != null) {
                for (Map<String, Object> command : commands.values()) {
                    Object permission = command.get("permission");
                    if (permission instanceof String value) {
                        for (String node : value.split("[;,]")) addPermissionNode(nodes, node);
                    }
                }
            }
        }

        // Paper's command map includes the live command tree, including vanilla Minecraft
        // commands and dynamically registered plugin commands. Reflection keeps this optional
        // across server implementations; the permission registry/metadata above remain fallback.
        try {
            Object commandMap = Bukkit.getServer().getClass().getMethod("getCommandMap").invoke(Bukkit.getServer());
            Object knownCommands = commandMap.getClass().getMethod("getKnownCommands").invoke(commandMap);
            if (knownCommands instanceof Map<?, ?> commands) {
                for (Map.Entry<?, ?> entry : commands.entrySet()) {
                    String commandKey = String.valueOf(entry.getKey()).toLowerCase(Locale.ROOT);
                    Object command = entry.getValue();
                    try {
                        Object permission = command.getClass().getMethod("getPermission").invoke(command);
                        if (permission instanceof String value) {
                            for (String node : value.split("[;,]")) addPermissionNode(nodes, node);
                        }
                    } catch (ReflectiveOperationException ignored) { }
                    if (commandKey.startsWith("minecraft:")) {
                        addPermissionNode(nodes, "minecraft.command." + commandKey.substring("minecraft:".length()));
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            plugin.getLogger().fine("Live command permission discovery unavailable: " + exception.getMessage());
        }

        // Preserve configured nodes even if their source plugin is temporarily offline.
        for (String configured : plugin.getConfig().getStringList("ranks." + rankId + ".permissions")) {
            addPermissionNode(nodes, configured);
        }
        return new ArrayList<>(nodes);
    }

    private void addPermissionNode(Set<String> nodes, String raw) {
        if (raw == null) return;
        String node = raw.trim().toLowerCase(Locale.ROOT);
        if (!node.isEmpty() && node.length() <= 200 && node.matches("[a-z0-9_.:-]+")) nodes.add(node);
    }

    List<String> suggestPermissionNodes(String rankId, String prefix) {
        String id = rankId != null && plugin.getConfig().isConfigurationSection("ranks." + rankId)
                ? rankId : "member";
        String startsWith = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        return collectAllPermissionNodes(id).stream()
                .filter(node -> node.startsWith(startsWith))
                .limit(200)
                .toList();
    }

    private List<String> rankPermissionChoices(String id) {
        List<String> result = new ArrayList<>(List.of("servertoolkit.fly", "servertoolkit.god", "servertoolkit.staff",
                "servertoolkit.rtp", "servertoolkit.vanish", "servertoolkit.vanish.see", "servertoolkit.kit.manage",
                "servertoolkit.ban", "servertoolkit.ban.manage", "servertoolkit.rank.manage"));
        for (String permission : plugin.getConfig().getStringList("ranks." + id + ".permissions"))
            if (!result.contains(permission)) result.add(permission);
        return result;
    }

    private ItemStack actionItem(Material material, String title, String lore, String action) {
        ItemStack item = menuItem(material, title, lore); setMenuAction(item, action); return item;
    }

    private void setMenuAction(ItemStack item, String action) {
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(menuAction, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
    }

    private boolean canManageRanks(Player player) {
        return player.isOp() || player.hasPermission("servertoolkit.rank.manage");
    }

    private void promptRankInput(Player player, String type, String rankId) {
        if (type.equals("permission")) {
            player.closeInventory();
            player.sendMessage(color("&ePermission mit TAB-Autovervollständigung hinzufügen:"));
            player.sendMessage(color("&f/rank perm " + rankId + " add minecraft"));
            player.sendMessage(color("&7Tippe nach &fminecraft &7weitere Buchstaben oder drücke TAB, um passende Nodes durchzugehen."));
            return;
        }
        pendingRankInputs.put(player.getUniqueId(), new PendingRankInput(type, rankId));
        player.closeInventory();
        player.sendMessage(color(type.equals("prefix")
                ? "&eGib den neuen Prefix mit optionalen &-Farbcodes im Chat ein."
                : type.equals("display") ? "&eGib den neuen Anzeigenamen im Chat ein."
                : "&eGib eine Rang-ID ein (a-z, 0-9, _ oder -)."));
        player.sendMessage(color("&7Abbrechen mit: &fcancel"));
    }

    @EventHandler
    public void onRankInput(AsyncPlayerChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PendingRankInput pending = pendingRankInputs.get(uuid);
        if (pending == null) return;
        event.setCancelled(true);
        String text = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = event.getPlayer();
            if (text.equalsIgnoreCase("cancel")) {
                pendingRankInputs.remove(uuid); player.sendMessage(color("&7Rangbearbeitung abgebrochen.")); return;
            }
            if (!canManageRanks(player)) { pendingRankInputs.remove(uuid); player.sendMessage(color("&cDafür hast du keine Rechte.")); return; }
            if (pending.type().equals("newrank")) {
                String id = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
                pendingRankInputs.remove(uuid);
                if (id.isBlank() || plugin.getConfig().isConfigurationSection("ranks." + id)) {
                    player.sendMessage(color("&cUngültige oder bereits vorhandene Rang-ID.")); openRankMenu(player); return;
                }
                plugin.getConfig().set("ranks." + id + ".display", id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1));
                plugin.getConfig().set("ranks." + id + ".prefix", "&7" + id.toUpperCase(Locale.ROOT));
                plugin.getConfig().set("ranks." + id + ".weight", 0); plugin.getConfig().set("ranks." + id + ".max-homes", 1);
                plugin.saveConfig(); publishRankSettings(); player.sendMessage(color("&aRang &f" + id + " &aerstellt.")); openRankEditor(player, id); return;
            }
            if (!plugin.getConfig().isConfigurationSection("ranks." + pending.rankId())) {
                pendingRankInputs.remove(uuid); player.sendMessage(color("&cDieser Rang existiert nicht mehr.")); return;
            }
            if (pending.type().equals("permission")) {
                pendingRankInputs.remove(uuid);
                String node = text.toLowerCase(Locale.ROOT);
                if (!node.matches("[a-z0-9_.:-]+") || node.contains("*")) {
                    player.sendMessage(color("&cUngültiger Permission-Node. Wildcards sind nicht erlaubt."));
                    openVanillaPermissionMenu(player, pending.rankId(), 0);
                    return;
                }
                String path = "ranks." + pending.rankId() + ".permissions";
                List<String> permissions = new ArrayList<>(plugin.getConfig().getStringList(path));
                if (!permissions.contains(node)) permissions.add(node);
                plugin.getConfig().set(path, permissions);
                plugin.saveConfig(); publishRankSettings();
                for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(pending.rankId())) refreshPlayer(online);
                player.sendMessage(color("&aPermission &f" + node + " &awurde hinzugefügt."));
                openVanillaPermissionMenu(player, pending.rankId(), 0);
                return;
            }
            if (text.isBlank() || text.length() > 48 || text.chars().anyMatch(Character::isISOControl)) {
                player.sendMessage(color("&cText muss 1 bis 48 Zeichen lang sein.")); return;
            }
            String path = "ranks." + pending.rankId() + (pending.type().equals("prefix") ? ".prefix" : ".display");
            plugin.getConfig().set(path, text); plugin.saveConfig(); publishRankSettings(); pendingRankInputs.remove(uuid);
            for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(pending.rankId())) refreshPlayer(online);
            player.sendMessage(color("&aRang wurde gespeichert.")); openRankEditor(player, pending.rankId());
        });
    }

    private void openVoiceMenu(Player player) {
        String accent = plugin.getConfig().getString("voice-menu.accent", "&b");
        List<PopupMenuManager.MenuOption> options = List.of(
                new PopupMenuManager.MenuOption("Voice-GUI öffnen", "Drücke im Spiel V.", () -> player.sendMessage(color("&7Öffne die Voice-GUI mit &fV&7."))),
                new PopupMenuManager.MenuOption("Mikrofon & Einstellungen", "In der Voice-GUI das Zahnrad wählen.", () -> player.sendMessage(color("&7Öffne mit &fV &7die Einstellungen."))),
                new PopupMenuManager.MenuOption("Gruppe erstellen", "Voice-GUI mit V öffnen und Gruppe wählen.", () -> player.sendMessage(color("&7Öffne mit &fV &7die Gruppen-Auswahl.")))
        );
        plugin.popupMenuManager().showMenu(player, "Simple Voice Chat", "Voice-Chat-Hilfe (" + ChatColor.stripColor(color(accent)) + ")", options);
    }

    private ItemStack menuItem(Material material, String title, String lore) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(title)); meta.setLore(List.of(color(lore))); item.setItemMeta(meta); return item;
    }

    private ItemStack menuItem(Material material, String title, String lore, String extraLore) {
        ItemStack item = menuItem(material, title, lore);
        ItemMeta meta = item.getItemMeta();
        meta.setLore(List.of(color(lore), color(extraLore)));
        item.setItemMeta(meta);
        return item;
    }

    private String getRankId(OfflinePlayer player) { return rankData.getString("players." + player.getUniqueId(), "member"); }
    public String rankId(Player player) { return getRankId(player); }
    public String rankId(OfflinePlayer player) { return getRankId(player); }

    public boolean setRankFromCode(Player player, String rankId) {
        if (player == null || rankId == null || !rankId.matches("[a-zA-Z0-9_-]{1,32}")
                || !plugin.getConfig().isConfigurationSection("ranks." + rankId)) return false;
        rankData.set("players." + player.getUniqueId(), rankId.toLowerCase(Locale.ROOT));
        saveRanks();
        refreshPlayer(player);
        if (plugin.networkSyncManager() != null) plugin.networkSyncManager().publishRank(player, player.getUniqueId(), rankId);
        return true;
    }

    void applySyncedRank(UUID uuid, String rankId) {
        applyingRankSettingsSync = true;
        String path = "ranks." + rankId;
        if (!plugin.getConfig().isConfigurationSection(path)) {
            // Create a safe placeholder so custom ranks can travel between servers
            // even when their local rank configuration has not been copied yet.
            plugin.getConfig().set(path + ".display", rankId);
            plugin.getConfig().set(path + ".prefix", "&7" + rankId.toUpperCase(Locale.ROOT));
            plugin.getConfig().set(path + ".weight", 0);
            plugin.getConfig().set(path + ".max-homes", 1);
            plugin.saveConfig();
            plugin.getLogger().warning("Proxy sent rank '" + rankId + "' which was not configured locally; created a basic rank entry. Copy its full rank configuration to synchronize permissions and prefix.");
        }
        applyingRankSettingsSync = false;
        rankData.set("players." + uuid, rankId);
        saveRanks();
        refreshPlayer(Bukkit.getPlayer(uuid));
    }
    public int maxHomes(Player player) { return Math.max(1, plugin.getConfig().getInt("ranks." + getRankId(player) + ".max-homes", 1)); }
    private String rankPrefix(String id) { return color(plugin.getConfig().getString("ranks." + id + ".prefix", "&7")); }
    String exportRankSettings() {
        YamlConfiguration snapshot = new YamlConfiguration();
        if (plugin.getConfig().getConfigurationSection("ranks") != null) {
            var ranks = plugin.getConfig().getConfigurationSection("ranks");
            for (String id : ranks.getKeys(false)) {
                var section = ranks.getConfigurationSection(id);
                if (section != null) snapshot.set("ranks." + id, section.getValues(false));
            }
        }
        return snapshot.saveToString();
    }

    void importRankSettings(String yaml) throws Exception {
        applyingRankSettingsSync = true;
        YamlConfiguration snapshot = new YamlConfiguration();
        snapshot.loadFromString(yaml);
        plugin.getConfig().set("ranks", null);
        if (snapshot.getConfigurationSection("ranks") != null) {
            for (String id : snapshot.getConfigurationSection("ranks").getKeys(false))
                plugin.getConfig().set("ranks." + id, snapshot.get("ranks." + id));
        }
        plugin.saveConfig();
        applyingRankSettingsSync = false;
        refreshAllNameplates();
    }

    private void publishRankSettings() {
        if (!applyingRankSettingsSync && plugin.networkSyncManager() != null)
            plugin.networkSyncManager().publishShared("ranksettings", exportRankSettings());
    }

    private void saveRanks() {
        try {
            rankData.save(rankFile);
            // Player rank assignments are synchronized as individual rank records.
        } catch (IOException e) { plugin.getLogger().severe("Konnte ranks.yml nicht speichern: " + e.getMessage()); }
    }

    public void refreshPlayerDisplay(Player player) {
        refreshPlayer(player);
        refreshAllNameplates();
    }

    void refreshAllNameplates() {
        for (Player viewer : Bukkit.getOnlinePlayers()) updateScoreboard(viewer);
    }

    private void refreshPlayer(Player player) {
        if (player == null) return;
        String id = getRankId(player);
        String prefix = rankPrefix(id);
        String nick = plugin.contentToolsManager() == null ? null : plugin.contentToolsManager().nickName(player);
        String clan = plugin.clanManager() == null ? null : plugin.clanManager().clanName(player.getUniqueId());
        String clanTag = clan == null || clan.isBlank() ? "" : color(" &8[&e" + clan + "&8]");
        String shownName = nick == null ? prefix + player.getName() + clanTag
                : rankPrefix("member") + nick + clanTag;
        player.setPlayerListName(shownName);
        player.setDisplayName(shownName);
        // The nick is rendered by the disguised player profile. Do not add a
        // separate custom entity label, which can duplicate or expose the account name.
        player.setCustomName(null);
        player.setCustomNameVisible(false);
        PermissionAttachment previous = rankAttachments.remove(player.getUniqueId());
        if (previous != null) previous.remove();
        PermissionAttachment attachment = player.addAttachment(plugin);
        for (String permission : plugin.getConfig().getStringList("ranks." + id + ".permissions")) attachment.setPermission(permission, true);
        rankAttachments.put(player.getUniqueId(), attachment);
        updateScoreboard(player);
    }

    void updateScoreboard(Player player) {
        ScoreboardManager manager = Bukkit.getScoreboardManager(); if (manager == null) return;
        Scoreboard board = manager.getNewScoreboard();

        // Every viewer gets a scoreboard containing every online player's team.
        // Previously only the viewer's own team was added, so other nameplates stayed blank.
        for (Player target : Bukkit.getOnlinePlayers()) {
            boolean targetNicked = plugin.contentToolsManager() != null
                    && plugin.contentToolsManager().nickName(target) != null;
            // A nick always uses the default Spieler rank, regardless of the player's real rank.
            String displayRank = targetNicked ? "member" : getRankId(target);
            String nickName = targetNicked ? plugin.contentToolsManager().nickName(target) : null;
            // Scoreboard teams must use the real profile name as their entry.
            // Using the nickname here means the team is not attached to the player,
            // which removes the rank prefix and clan suffix entirely.
            String shownPlayerName = target.getName();
            boolean showVanishMarker = plugin.moderationManager() != null
                    && plugin.moderationManager().isVanished(target)
                    && plugin.moderationManager().canSeeVanish(player, target);
            String headPrefix = (showVanishMarker ? color("&c[V] ") : "") + rankPrefix(displayRank) + " ";
            String clan = plugin.clanManager() == null ? null
                    : plugin.clanManager().clanName(target.getUniqueId());
            String headSuffix = clan == null || clan.isBlank() ? "" : color(" &8[&e" + clan + "&8]");
            if (headPrefix.length() > 64) headPrefix = headPrefix.substring(0, 64);
            if (headSuffix.length() > 64) headSuffix = headSuffix.substring(0, 64);
            String teamName = "aio" + target.getUniqueId().toString().replace("-", "").substring(0, 13);
            var team = board.registerNewTeam(teamName);
            team.setPrefix(headPrefix);
            team.setSuffix(headSuffix);
            // Keep the real profile as the team entry. Nicked players have their vanilla
            // label hidden and receive a separate tracked TextDisplay nameplate.
            team.addEntry(shownPlayerName);
            // Keep nameplates visible for everyone, including players using /nick.
            team.setOption(org.bukkit.scoreboard.Team.Option.NAME_TAG_VISIBILITY,
                    targetNicked ? org.bukkit.scoreboard.Team.OptionStatus.NEVER
                            : org.bukkit.scoreboard.Team.OptionStatus.ALWAYS);
        }
        boolean nicked = plugin.contentToolsManager() != null
                && plugin.contentToolsManager().nickName(player) != null;

        if (plugin.getConfig().getBoolean("scoreboard.enabled", false)) {
            Objective objective = board.registerNewObjective("stinfo", "dummy", color(plugin.getConfig().getString("scoreboard.title", "&6&lAllInOne Survival")));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            String prefix = rankPrefix(getRankId(player));
            List<String> lines = new ArrayList<>();
            lines.add(color("&8&m----------------"));
            if (!nicked) lines.add(color("&fRang: " + prefix));
            lines.add(color("&fWelt: &a" + player.getWorld().getName()));
            lines.add(color("&6Geld: &f" + plugin.economyManager().compactFormatted(player.getUniqueId())));
            lines.add(color("&fSpielzeit: &b" + plugin.playtimeManager().format(plugin.playtimeManager().liveSeconds(player))));
            lines.add(color("&fKopfgeld: &e" + plugin.economyManager().compactAmount(plugin.bountyManager().bounty(player.getUniqueId())) + " Coins"));
            if (plugin.isBabyMode() && plugin.combatStatsManager() != null) {
                lines.add(color("&dBabyScore: &f" + plugin.combatStatsManager().babyScore(player.getUniqueId())));
            }
            int score = lines.size();
            for (String line : lines) objective.getScore(line).setScore(score--);
            String logoEntry = "§0";
            var logoTeam = board.registerNewTeam("aio_logo");
            logoTeam.prefix(Component.text("\uE000").font(Key.key("allinonemc", "logo")));
            logoTeam.addEntry(logoEntry);
            objective.getScore(logoEntry).setScore(lines.size() + 1);
        }
        player.setScoreboard(board);
    }

    @EventHandler public void onRankJoin(PlayerJoinEvent event) { Bukkit.getScheduler().runTask(plugin, () -> refreshPlayer(event.getPlayer())); }
    @EventHandler public void onRankQuit(PlayerQuitEvent event) {
        PermissionAttachment attachment = rankAttachments.remove(event.getPlayer().getUniqueId());
        if (attachment != null) attachment.remove();
    }

    @EventHandler public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0
                || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        ItemStack item = event.getCurrentItem();
        if (item == null || !item.hasItemMeta()) return;
        String action = item.getItemMeta().getPersistentDataContainer().get(menuAction, PersistentDataType.STRING);
        if (action == null) {
            if (holder.type.equals("ranks") && event.getRawSlot() != 22 && item.getType() == Material.NAME_TAG) {
                // Compatibility with rank icons from old menus that do not carry action metadata.
                String rank = plugin.getConfig().getConfigurationSection("ranks").getKeys(false).stream()
                        .filter(id -> item.getItemMeta().getDisplayName().contains(ChatColor.stripColor(rankPrefix(id))))
                        .findFirst().orElse(null);
                if (rank != null) openRankEditor(player, rank);
            }
            return;
        }
        if (action.equals("newrank")) { promptRankInput(player, "newrank", ""); return; }
        if (action.equals("back")) { openRankMenu(player); return; }
        if (action.startsWith("openrank:")) { openRankEditor(player, action.substring("openrank:".length())); return; }
        if (action.startsWith("edit:")) { openRankEditor(player, action.substring("edit:".length())); return; }
        if (action.startsWith("prefix:")) { promptRankInput(player, "prefix", action.substring("prefix:".length())); return; }
        if (action.startsWith("display:")) { promptRankInput(player, "display", action.substring("display:".length())); return; }
        if (action.startsWith("assign:")) { openRankAssignees(player, action.substring("assign:".length())); return; }
        if (action.startsWith("assignplayer:")) {
            String[] parts = action.split(":", 3);
            if (parts.length != 3) return;
            Player target = Bukkit.getPlayer(UUID.fromString(parts[2]));
            if (target == null) { player.sendMessage(color("&cDer Spieler ist nicht mehr online.")); openRankAssignees(player, parts[1]); return; }
            rankData.set("players." + target.getUniqueId(), parts[1]); saveRanks(); refreshPlayer(target);
            plugin.networkSyncManager().publishRank(player, target.getUniqueId(), parts[1]);
            plugin.networkSyncManager().publish(target);
            player.sendMessage(color("&aRang &f" + parts[1] + " &aan &f" + target.getName() + " &avergeben."));
            openRankEditor(player, parts[1]); return;
        }
        if (action.startsWith("homes+") || action.startsWith("homes-")) {
            String id = action.substring(7);
            String path = "ranks." + id + ".max-homes";
            int value = plugin.getConfig().getInt(path, 1) + (action.charAt(5) == '+' ? 1 : -1);
            plugin.getConfig().set(path, Math.max(1, Math.min(100, value))); plugin.saveConfig(); publishRankSettings(); openRankEditor(player, id); return;
        }
        if (action.startsWith("weight+") || action.startsWith("weight-")) {
            String id = action.substring(8);
            String path = "ranks." + id + ".weight";
            int value = plugin.getConfig().getInt(path, 0) + (action.charAt(6) == '+' ? 1 : -1);
            plugin.getConfig().set(path, Math.max(-1000, Math.min(1000, value))); plugin.saveConfig(); publishRankSettings(); openRankEditor(player, id); return;
        }
        if (action.startsWith("vanillaperms:")) {
            openVanillaPermissionMenu(player, action.substring("vanillaperms:".length()), 0); return;
        }
        if (action.startsWith("vanillaadd:")) {
            promptRankInput(player, "permission", action.substring("vanillaadd:".length())); return;
        }
        if (action.startsWith("vanillapage:")) {
            String[] parts = action.split(":", 3);
            if (parts.length == 3) openVanillaPermissionMenu(player, parts[1], Integer.parseInt(parts[2]));
            return;
        }
        if (action.startsWith("vanillaperm:")) {
            String[] parts = action.split(":", 4);
            if (parts.length != 4) return;
            String path = "ranks." + parts[1] + ".permissions";
            List<String> permissions = new ArrayList<>(plugin.getConfig().getStringList(path));
            if (!permissions.remove(parts[3])) permissions.add(parts[3]);
            plugin.getConfig().set(path, permissions);
            plugin.saveConfig(); publishRankSettings();
            for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(parts[1])) refreshPlayer(online);
            openVanillaPermissionMenu(player, parts[1], Integer.parseInt(parts[2]));
            return;
        }
        if (action.startsWith("perm:")) {
            String[] parts = action.split(":", 3);
            if (parts.length != 3) return;
            String path = "ranks." + parts[1] + ".permissions";
            List<String> permissions = plugin.getConfig().getStringList(path);
            if (permissions.remove(parts[2])) { /* toggled off */ }
            else permissions.add(parts[2]);
            plugin.getConfig().set(path, permissions); plugin.saveConfig(); publishRankSettings();
            for (Player online : Bukkit.getOnlinePlayers()) if (getRankId(online).equals(parts[1])) refreshPlayer(online);
            openRankEditor(player, parts[1]);
        }
    }

    private Player targetOrSelf(Player sender, String[] args) {
        if (args.length == 0) return sender;
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) sender.sendMessage(color("&cDer Spieler muss online sein."));
        return target;
    }

    @EventHandler
    public void onGodDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && godPlayers.contains(player.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onTrashClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof TrashHolder) event.getInventory().clear();
    }

    private String color(String message) { return ChatColor.translateAlternateColorCodes('&', message); }

    private static final class TrashHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private static final class MenuHolder implements InventoryHolder {
        private final String type; private final String rankId;
        private MenuHolder(String type) { this(type, ""); }
        private MenuHolder(String type, String rankId) { this.type = type; this.rankId = rankId; }
        @Override public Inventory getInventory() { return null; }
    }

    private record PendingRankInput(String type, String rankId) {}

    private record ConfigurationSectionLike(org.bukkit.configuration.ConfigurationSection section) {
        List<String> keys() { return section == null ? List.of() : new ArrayList<>(section.getKeys(false)); }
    }
}
