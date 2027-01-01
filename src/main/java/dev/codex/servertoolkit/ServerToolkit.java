package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

public final class ServerToolkit extends JavaPlugin implements Listener, CommandExecutor {
    private boolean lobbyMode;
    private boolean lifestealMode;
    private boolean babyMode;
    private BabyModeManager babyModeManager;
    private ModeNpcManager modeNpcManager;
    private LifestealManager lifestealManager;
    private ClanManager clanManager;
    private ClanDuelManager clanDuelManager;
    private MaceManager maceManager;
    private UtilityManager utilityManager;
    private MarketManager marketManager;
    private KitManager kitManager;
    private ModerationManager moderationManager;
    private SitManager sitManager;
    private LobbyManager lobbyManager;
    private EconomyManager economyManager;
    private PlayerFeaturesManager playerFeaturesManager;
    private NetworkSyncManager networkSyncManager;
    private ChatChannelManager chatChannelManager;
    private RedeemCodeManager redeemCodeManager;
    private PopupMenuManager popupMenuManager;
    private PlaytimeManager playtimeManager;
    private BountyManager bountyManager;
    private ContentToolsManager contentToolsManager;
    private ContentToolsGuiManager contentToolsGuiManager;
    private MissingGuiManager missingGuiManager;
    private SubcommandDialogManager subcommandDialogManager;
    private AuthManager authManager;
    private ReplayManager replayManager;
    private ReportAtlasGuiManager reportAtlasGuiManager;
    private CombatStatsManager combatStatsManager;
    private ControlManager controlManager;
    private ChristmasItemsManager christmasItemsManager;
    private SettingsManager settingsManager;
    private VirtualEnderChestManager virtualEnderChestManager;
    private WebDashboardManager webDashboardManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().addDefault("proxy.lobby-server", "Lobby");
        getConfig().addDefault("baby.lobby-world", "baby_lobby");
        getConfig().addDefault("baby.arena-world", "baby_arena");
        getConfig().addDefault("baby.map-generated", false);
        getConfig().options().copyDefaults(true);
        saveConfig();
        getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        String configuredMode = getConfig().getString("mode", "LOBBY");
        lobbyMode = configuredMode.equalsIgnoreCase("LOBBY");
        lifestealMode = configuredMode.equalsIgnoreCase("LIFESTEAL");
        babyMode = configuredMode.equalsIgnoreCase("BABY");
        authManager = new AuthManager(this);
        getServer().getPluginManager().registerEvents(this, this);
        clanManager = new ClanManager(this);
        clanDuelManager = new ClanDuelManager(this, clanManager);
        maceManager = new MaceManager(this, clanManager);
        economyManager = new EconomyManager(this);
        playerFeaturesManager = new PlayerFeaturesManager(this);
        utilityManager = new UtilityManager(this);
        settingsManager = new SettingsManager(this);
        virtualEnderChestManager = new VirtualEnderChestManager(this);
        contentToolsManager = new ContentToolsManager(this);
        contentToolsGuiManager = new ContentToolsGuiManager(this);
        missingGuiManager = new MissingGuiManager(this);
        networkSyncManager = new NetworkSyncManager(this);
        playtimeManager = new PlaytimeManager(this);
        bountyManager = new BountyManager(this);
        redeemCodeManager = new RedeemCodeManager(this);
        popupMenuManager = new PopupMenuManager(this);
        subcommandDialogManager = new SubcommandDialogManager(this);
        marketManager = new MarketManager(this);
        kitManager = new KitManager(this);
        moderationManager = new ModerationManager(this);
        chatChannelManager = new ChatChannelManager(this);
        replayManager = new ReplayManager(this);
        reportAtlasGuiManager = new ReportAtlasGuiManager(this, replayManager);
        combatStatsManager = new CombatStatsManager(this);
        if (lifestealMode) lifestealManager = new LifestealManager(this, combatStatsManager);
        if (babyMode) babyModeManager = new BabyModeManager(this);
        modeNpcManager = new ModeNpcManager(this);
        controlManager = new ControlManager(this);
        christmasItemsManager = new ChristmasItemsManager(this);
        sitManager = new SitManager(this);
        lobbyManager = new LobbyManager(this);
        WorldSpawnManager worldSpawnManager = new WorldSpawnManager();
        for (String name : new String[]{"spawn", "setspawn", "sethome", "home", "homes", "delhome", "rtp", "clan", "clanduel", "mace",
                "gm", "fly", "god", "invsee", "echest", "ecsee", "trash", "ranks", "rank", "voice", "ah", "order", "orders", "kit",
                "ban", "punish", "banpreset", "banrank", "banhammer", "vanish", "hub", "lobby", "fakebase", "fakore", "money", "eco", "pay", "sell", "shop", "tpa", "tpahere", "tpaccept", "tpdeny", "code", "setcode", "menu", "bounty", "playtime", "sit", "lag", "crash", "nick", "unnick", "prank", "sudo", "control", "register", "login", "logout", "report", "atlas", "stats", "sign", "christmasitems", "ci", "settings", "sync", "hearts", "baby", "modenpc", "webadmin", "chan", "modmenu"}) {
            registerCommandBridge(name, switch (name) {
                case "sit" -> List.of("s");
                case "lag" -> List.of("lg");
                case "crash" -> List.of("cr");
                case "nick" -> List.of("n");
                case "unnick" -> List.of("un");
                case "sudo" -> List.of("sd");
                case "settings" -> List.of("set");
                default -> List.of();
            }, (sender, args) -> {
                if (name.equals("fakebase") || name.equals("fakore")) worldSpawnManager.onCommand(sender, null, name, args);
                else onCommand(sender, null, name, args);
            });
        }
        registerCommandBridge("servers", List.of("servermenu"), (sender, args) -> onCommand(sender, null, "servers", args));
        // Shortcuts for Minecraft vanilla commands. Namespaced dispatch preserves the original command and its permission checks.
        String[][] vanillaShortcuts = {
                {"adv", "advancement"}, {"attr", "attribute"}, {"bbar", "bossbar"},
                {"clr", "clear"}, {"cln", "clone"}, {"dmg", "damage"}, {"dat", "data"},
                {"dp", "datapack"}, {"dbg", "debug"}, {"dgm", "defaultgamemode"},
                {"diff", "difficulty"}, {"ef", "effect"}, {"ench", "enchant"},
                {"ex", "execute"}, {"fl", "fill"}, {"force", "forceload"},
                {"fn", "function"}, {"gm", "gamemode"}, {"gr", "gamerule"}, {"g", "give"},
                {"it", "item"}, {"ki", "kill"}, {"lc", "locate"}, {"lt", "loot"},
                {"mmsg", "msg"}, {"par", "particle"}, {"plc", "place"}, {"ps", "playsound"},
                {"rand", "random"}, {"rcp", "recipe"}, {"rd", "ride"}, {"sch", "schedule"},
                {"scb", "scoreboard"}, {"sb", "setblock"}, {"sw", "setworldspawn"},
                {"spn", "spawnpoint"}, {"spec", "spectate"}, {"spr", "spreadplayers"},
                {"ss", "stopsound"}, {"sum", "summon"}, {"tg", "tag"}, {"te", "team"},
                {"tmc", "teammsg"}, {"tp", "teleport"}, {"trg", "trigger"}, {"trw", "tellraw"},
                {"wet", "weather"}, {"wb", "worldborder"}, {"wl", "whitelist"},
                {"tit", "title"}, {"tm", "time"}, {"w", "tell"}, {"r", "msg"},
                {"o", "op"}, {"do", "deop"}, {"kk", "kick"}, {"ls", "list"},
                {"st", "stop"}, {"sa", "say"}, {"rl", "reload"}, {"pub", "publish"},
                {"save", "save-all"}, {"son", "save-on"}, {"soff", "save-off"},
                {"j", "jfr"}, {"pf", "perf"}, {"tk", "tick"}, {"bi", "ban-ip"},
                {"bl", "banlist"}, {"pd", "pardon"}, {"pdi", "pardon-ip"}
        };
        for (String[] shortcut : vanillaShortcuts) {
            registerVanillaShortcut(shortcut[0], shortcut[1]);
        }
        webDashboardManager = new WebDashboardManager(this);
        getLogger().info("ServerToolkit gestartet im " + (lobbyMode ? "LOBBY" : babyMode ? "BABY" : lifestealMode ? "LIFESTEAL" : "SURVIVAL") + "-Modus.");
    }

    @EventHandler
    public void onResourcePackJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!event.getPlayer().isOnline()) return;
            String url = getConfig().getString("resource-pack.url", "").trim();
            String hash = getConfig().getString("resource-pack.sha1", "").trim();
            if (url.isEmpty()) return;
            if (hash.matches("(?i)[0-9a-f]{40}")) {
                event.getPlayer().setResourcePack(url, java.util.HexFormat.of().parseHex(hash), false);
            } else {
                event.getPlayer().setResourcePack(url);
            }
        }, 40L);
    }

    @EventHandler
    public void onQuickMenuAction(PlayerCustomClickEvent event) {
        if (!(event.getCommonConnection() instanceof PlayerGameConnection connection)) return;
        if (!event.getIdentifier().namespace().equals("allinonemc")) return;
        Player player = connection.getPlayer();
        if (!player.hasPermission("servertoolkit.menu.open")) {
            player.sendMessage(color("&cDu darfst das Hauptmenü nicht öffnen."));
            return;
        }
        String action = event.getIdentifier().value();
        if (combatStatsManager != null && combatStatsManager.isInCombat(player)
                && !player.isOp() && !player.hasPermission("servertoolkit.admin")
                && !player.hasPermission("servertoolkit.combat.bypass")
                && !action.equals("menu_ah") && !action.equals("menu_orders")) {
            player.sendMessage(color("&cDiese Aktion ist während eines Kampfes gesperrt."));
            return;
        }
        String command;
        String permission;
        switch (action) {
            case "menu_spawn" -> { command = "spawn"; permission = "servertoolkit.menu.spawn"; }
            case "menu_rtp" -> { command = "rtp"; permission = "servertoolkit.menu.rtp"; }
            case "menu_shop" -> { command = "shop"; permission = "servertoolkit.menu.shop"; }
            case "menu_sell" -> { command = "sell hand"; permission = "servertoolkit.menu.sell"; }
            case "menu_clan" -> { command = "clan"; permission = "servertoolkit.menu.clan"; }
            case "menu_kit" -> { command = "kit"; permission = "servertoolkit.menu.kit"; }
            case "menu_ranks" -> { command = "ranks"; permission = "servertoolkit.menu.ranks"; }
            case "menu_ah" -> { command = "ah"; permission = "servertoolkit.menu.ah"; }
            case "menu_orders" -> { command = "orders"; permission = "servertoolkit.menu.orders"; }
            case "menu_mace" -> { command = "mace"; permission = "servertoolkit.menu.mace"; }
            case "menu_servers" -> { command = "servers"; permission = "servertoolkit.menu.servers"; }
            case "menu_homes" -> { command = "homes"; permission = "servertoolkit.menu.homes"; }
            case "menu_voice" -> { command = "voice"; permission = "servertoolkit.menu.voice"; }
            case "menu_bounty" -> { command = "bounty"; permission = "servertoolkit.menu.bounty"; }
            case "menu_playtime" -> { command = "playtime"; permission = "servertoolkit.menu.playtime"; }
            case "menu_all" -> { command = "menu"; permission = "servertoolkit.menu.open"; }
            default -> { return; }
        }
        if (!player.hasPermission(permission)) {
            player.sendMessage(color("&cDafür hast du keine Berechtigung."));
            return;
        }
        player.performCommand(command);
    }

    @Override
    public void onDisable() {
        if (webDashboardManager != null) webDashboardManager.shutdown();
        if (authManager != null) authManager.shutdown();
        if (maceManager != null) maceManager.shutdown();
        if (replayManager != null) replayManager.shutdown();
        if (combatStatsManager != null) combatStatsManager.shutdown();
        if (controlManager != null) controlManager.shutdown();
        getServer().getMessenger().unregisterIncomingPluginChannel(this, NetworkSyncManager.CHANNEL);
        getServer().getMessenger().unregisterOutgoingPluginChannel(this, NetworkSyncManager.CHANNEL);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p && args.length == 0 && subcommandDialogManager.openIfRoot(p, label)) return true;
        switch (label.toLowerCase(java.util.Locale.ROOT)) {
            case "webadmin" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Nur im Spiel verfügbar."); return true; }
                if (!p.hasPermission("servertoolkit.webadmin")) { p.sendMessage(color("&cDu benötigst servertoolkit.webadmin.")); return true; }
                String webCode = webDashboardManager == null ? null : webDashboardManager.issueCode(p);
                if (webCode == null) p.sendMessage(color("&cWeb-Dashboard ist derzeit nicht verfügbar."));
                else {
                    p.sendMessage(color("&aDein einmaliger Website-Code: &f&l" + webCode));
                    p.sendMessage(color("&7Gültig für 5 Minuten. Nur einmal verwendbar."));
                    p.sendMessage(color("&7Die Website-URL findest du in der Server-Konsole."));
                }
                return true;
            }
            case "gm" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(color("&cDieser Befehl ist nur im Spiel verfügbar."));
                    return true;
                }
                if (!p.hasPermission("minecraft.command.gamemode") && !p.isOp()) {
                    p.sendMessage(color("&cDafür hast du keine Berechtigung."));
                    return true;
                }
                if (args.length != 1) {
                    p.sendMessage(color("&eNutzung: /gm <0|1|2|3|survival|creative|adventure|spectator>"));
                    return true;
                }
                org.bukkit.GameMode mode = switch (args[0].toLowerCase(Locale.ROOT)) {
                    case "0", "s", "survival" -> org.bukkit.GameMode.SURVIVAL;
                    case "1", "c", "creative" -> org.bukkit.GameMode.CREATIVE;
                    case "2", "a", "adventure" -> org.bukkit.GameMode.ADVENTURE;
                    case "3", "sp", "spectator" -> org.bukkit.GameMode.SPECTATOR;
                    default -> null;
                };
                if (mode == null) {
                    p.sendMessage(color("&cUngültiger Spielmodus. Nutze 0, 1, 2 oder 3."));
                    return true;
                }
                p.setGameMode(mode);
                p.sendMessage(color("&aSpielmodus geändert zu &f" + mode.name().toLowerCase(Locale.ROOT) + "&a."));
                return true;
            }
            case "menu" -> {
                if (sender instanceof Player p) missingGuiManager.openMain(p);
                else sender.sendMessage("Nur im Spiel verfügbar.");
                return true;
            }
            case "modmenu" -> {
                if (sender instanceof Player p) missingGuiManager.openModMenu(p);
                else sender.sendMessage("Nur im Spiel verfügbar.");
                return true;
            }
            case "code" -> {
                if (sender instanceof Player p && args.length == 0) missingGuiManager.openCode(p);
                else redeemCodeManager.handleRedeem(sender, args);
                return true;
            }
            case "setcode" -> {
                if (sender instanceof Player p && args.length == 0) missingGuiManager.openSetCode(p);
                else redeemCodeManager.handleCreate(sender, args);
                return true;
            }
            case "sign" -> { if (sender instanceof Player p) christmasItemsManager.sign(p); else sender.sendMessage("Nur im Spiel verfügbar."); return true; }
            case "christmasitems", "ci" -> { christmasItemsManager.handle(sender, args); return true; }
            case "report" -> { if (sender instanceof Player p) reportAtlasGuiManager.handleReport(p, args); else replayManager.handleReport(sender, args); return true; }
            case "atlas" -> {
                if (sender instanceof Player p) { if (args.length == 0) reportAtlasGuiManager.openAtlas(p); else replayManager.handleAtlas(p, args); }
                else sender.sendMessage("Dieser Befehl ist nur im Spiel verfügbar.");
                return true;
            }

            case "sync" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Sync muss von einem Spieler auf dem Quellserver ausgeführt werden."); return true; }
                if (!p.hasPermission("servertoolkit.sync") && !p.isOp()) { p.sendMessage(color("&cDafür hast du keine Rechte.")); return true; }
                if (args.length != 3) { p.sendMessage(color("&eNutzung: /sync <rank|ranksettings|codes|clan|settings|money|bounty|stats> <Quellserver> <Zielserver>")); return true; }
                String type = args[0].toLowerCase(Locale.ROOT);
                if (!List.of("rank", "ranksettings", "codes", "clan", "settings", "money", "bounty", "stats").contains(type)) {
                    p.sendMessage(color("&cUngültiger Datentyp. Erlaubt: rank, ranksettings, codes, clan, settings, money, bounty, stats.")); return true;
                }
                if (!args[1].matches("[A-Za-z0-9_-]{1,32}") || !args[2].matches("[A-Za-z0-9_-]{1,32}")) {
                    p.sendMessage(color("&cServernamen dürfen nur Buchstaben, Zahlen, _ und - enthalten.")); return true;
                }
                networkSyncManager.manualSync(p, type, args[1], args[2]);
                p.sendMessage(color("&7Sync-Anfrage für &e" + type + " &7von &e" + args[1] + " &7nach &e" + args[2] + " &7gesendet."));
                return true;
            }
            case "settings" -> { if (sender instanceof Player p) settingsManager.open(p); else sender.sendMessage("Nur im Spiel verfügbar."); return true; }
            case "hearts" -> {
                if (sender instanceof Player p && lifestealManager != null) lifestealManager.showHearts(p);
                else sender.sendMessage(color("&cDieser Befehl ist nur im Lifesteal-Modus verfügbar."));
                return true;
            }
            case "modenpc" -> { if (sender instanceof Player p) modeNpcManager.handleCommand(p, args); else sender.sendMessage("Nur im Spiel verfügbar."); return true; }
            case "baby" -> {
                if (babyModeManager != null && sender instanceof Player p) babyModeManager.handleCommand(p, args);
                else sender.sendMessage(color("&cDieser Befehl ist nur im BABY-Modus verfügbar."));
                return true;
            }
            case "stats" -> {
                if (sender instanceof Player p) {
                    if (args.length == 0) missingGuiManager.openStats(p);
                    else if (args.length == 1 && args[0].equalsIgnoreCase("me"))
                        combatStatsManager.handleStats(p, new String[0]);
                    else combatStatsManager.handleStats(p, args);
                } else sender.sendMessage("Nur im Spiel verfügbar.");
                return true;
            }
            case "playtime" -> {
                if (sender instanceof Player p) {
                    if (args.length == 0) missingGuiManager.openTargets(p, "playtime");
                    else playtimeManager.handle(p, args);
                } else sender.sendMessage("Nur im Spiel verfügbar.");
                return true;
            }
            case "lag" -> { contentToolsManager.handleLag(sender, args); return true; }
            case "crash" -> { contentToolsManager.handleCrash(sender, args); return true; }
            case "nick" -> { contentToolsManager.handleNick(sender, args); return true; }
            case "unnick" -> { contentToolsManager.handleUnnick(sender, args); return true; }
            case "prank" -> { contentToolsManager.handlePrank(sender, args); return true; }
            case "sudo" -> { handleSudo(sender, args); return true; }
            case "control" -> { controlManager.handle(sender, args); return true; }
            case "register", "login", "logout" -> { if (sender instanceof Player p) authManager.handle(p, label, args); else sender.sendMessage("Nur im Spiel verfügbar."); return true; }
            case "bounty" -> {
                if (sender instanceof Player p) {
                    if (args.length == 0) missingGuiManager.openTargets(p, "bounty");
                    else bountyManager.handle(p, args);
                } else sender.sendMessage("Nur im Spiel verfügbar.");
                return true;
            }
            case "ban" -> { moderationManager.handleBan(sender, args); return true; }
            case "punish" -> { moderationManager.handlePunish(sender, args); return true; }
            case "banpreset" -> { moderationManager.handlePreset(sender, args); return true; }
            case "banrank" -> { moderationManager.handleBanRanks(sender); return true; }
            case "money" -> {
                if (sender instanceof Player p && args.length == 0) missingGuiManager.openMoney(p);
                else economyManager.handle(sender, args);
                return true;
            }
            case "pay" -> {
                if (sender instanceof Player p && args.length == 0) missingGuiManager.openTargets(p, "pay");
                else economyManager.handle(sender, prepend("pay", args));
                return true;
            }
            case "eco" -> {
                if (sender instanceof Player p && args.length == 0) missingGuiManager.openEco(p);
                else economyManager.handle(sender, args);
                return true;
            }
            case "hub", "lobby" -> { connectToLobby(sender); return true; }
            case "sell", "shop", "rtp", "tpa", "tpahere", "tpaccept", "tpdeny" -> {
                if (sender instanceof Player p && label.equalsIgnoreCase("tpa") && args.length == 0) missingGuiManager.openTargets(p, "tpa");
                else playerFeaturesManager.onCommand(sender, command, label, args);
                return true;
            }
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Dieser Befehl ist nur im Spiel verfügbar.");
            return true;
        }
        switch (label.toLowerCase(java.util.Locale.ROOT)) {
            case "spawn" -> teleportSpawn(player);
            case "setspawn" -> {
                if (!player.hasPermission("servertoolkit.admin")) {
                    player.sendMessage(color("&cDafür hast du keine Rechte."));
                    return true;
                }
                saveLocation("spawn", player.getLocation());
                player.sendMessage(color("&aSpawn wurde gesetzt."));
            }
            case "sethome" -> {
                if (lobbyMode) {
                    player.sendMessage(color("&cHomes sind auf der Lobby deaktiviert."));
                    return true;
                }
                if (args.length == 0) { missingGuiManager.openHomes(player, false); return true; }
                String homeName = normalizeHomeName(args[0]);
                if (homeName == null) { player.sendMessage(color("&cName: 1-16 Zeichen, Buchstaben, Zahlen, _ oder -")); return true; }
                String base = "named-homes." + player.getUniqueId();
                ConfigurationSection currentHomes = getConfig().getConfigurationSection(base);
                if (getConfig().getConfigurationSection(base + "." + homeName) == null && currentHomes != null
                        && currentHomes.getKeys(false).size() >= utilityManager.maxHomes(player)) {
                    player.sendMessage(color("&cDein Rang erlaubt maximal " + utilityManager.maxHomes(player) + " Homes.")); return true;
                }
                saveLocation(base + "." + homeName, player.getLocation());
                player.sendMessage(color("&aHome &f" + homeName + " &agesetzt."));
            }
            case "home" -> {
                if (lobbyMode) {
                    player.sendMessage(color("&cHomes sind auf der Lobby deaktiviert."));
                    return true;
                }
                if (args.length == 0) { missingGuiManager.openHomes(player, false); return true; }
                String homeName = normalizeHomeName(args[0]);
                if (homeName == null) { player.sendMessage(color("&cUngültiger Home-Name.")); return true; }
                Location home = loadLocation("named-homes." + player.getUniqueId() + "." + homeName);
                if (home == null && homeName.equals("home")) home = loadLocation("homes." + player.getUniqueId());
                if (home == null) player.sendMessage(color("&cHome nicht gefunden. Nutze /homes oder /sethome <Name>."));
                else { player.teleport(home); player.sendMessage(color("&aTeleportiert zu Home &f" + homeName + "&a.")); }
            }
            case "homes" -> missingGuiManager.openHomes(player, false);
            case "delhome" -> {
                if (args.length == 0) missingGuiManager.openHomes(player, true);
                else deleteHome(player, args);
            }
            case "rtp" -> playerFeaturesManager.onCommand(sender, command, label, args);
            case "clan" -> clanManager.handle(player, args);
            case "chan" -> chatChannelManager.handle(sender, args);
            case "clanduel" -> clanDuelManager.handle(sender, args);
            case "mace" -> maceManager.onCommand(sender, command, label, args);
            case "fly", "god" -> {
                if (args.length == 0) missingGuiManager.openTargets(player, label);
                else utilityManager.onCommand(sender, command, label, args);
            }
            case "invsee", "ecsee" -> {
                if (args.length == 0) missingGuiManager.openTargets(player, label);
                else utilityManager.onCommand(sender, command, label, args);
            }
            case "echest", "trash", "ranks", "rank", "voice" ->
                    utilityManager.onCommand(sender, command, label, args);
            case "ah", "order", "orders" -> marketManager.onCommand(sender, command, label, args);
            case "kit" -> kitManager.handle(player, args);
            case "sit" -> {
                if (args.length > 0 && args[0].equalsIgnoreCase("gui")) missingGuiManager.openMain(player);
                else sitManager.onCommand(sender, null, label, args);
            }
            case "banhammer" -> moderationManager.handleHammer(player, args);
            case "vanish" -> moderationManager.handleVanish(player, args);
            case "servers" -> lobbyManager.openMenu(player);
            default -> { return false; }
        }
        return true;
    }

    private void handleSudo(CommandSender sender, String[] args) {
        if (!sender.hasPermission("servertoolkit.sudo")) {
            sender.sendMessage(color("&cDafür hast du keine Berechtigung."));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(color("&eNutzung: /sudo <Spieler> <Nachricht oder /Befehl>"));
            return;
        }
        Player target = getServer().getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(color("&cSpieler nicht online."));
            return;
        }
        String action = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        if (action.isBlank()) {
            sender.sendMessage(color("&cEs fehlt eine Nachricht oder ein Befehl."));
            return;
        }
        getLogger().warning("[SUDO] " + sender.getName() + " -> " + target.getName() + ": " + action);
        if (action.startsWith("/")) {
            boolean executed = target.performCommand(action.substring(1));
            sender.sendMessage(color("&aBefehl für &f" + target.getName() + " &aausgeführt: &f" + action
                    + (executed ? "" : " &7(der Befehl wurde nicht angenommen)")));
        } else {
            target.chat(action);
            sender.sendMessage(color("&aChatnachricht als &f" + target.getName() + " &agesendet."));
        }
    }

    private void registerVanillaShortcut(String shortcut, String vanillaCommand) {
        registerCommandBridge(shortcut, List.of(), (sender, args) -> {
            StringBuilder commandLine = new StringBuilder("minecraft:").append(vanillaCommand);
            for (String arg : args) {
                commandLine.append(' ');
                if (arg.chars().anyMatch(Character::isWhitespace) || arg.indexOf('"') >= 0) {
                    commandLine.append('"').append(arg.replace("\\\\", "\\\\\\\\").replace("\"", "\\\\\"")).append('"');
                } else {
                    commandLine.append(arg);
                }
            }
            getServer().dispatchCommand(sender, commandLine.toString());
        });
    }

    private void registerCommandBridge(String name, java.util.Collection<String> aliases,
                                       java.util.function.BiConsumer<CommandSender, String[]> executor) {
        BasicCommand basic = new BasicCommand() {
            @Override
            public void execute(CommandSourceStack source, String[] args) {
                executor.accept(source.getSender(), args);
            }

            @Override
            public String permission() {
                return commandPermission(name);
            }

            @Override
            public java.util.Collection<String> suggest(CommandSourceStack source, String[] args) {
                if (name.equals("sudo") && args.length <= 1) {
                    String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    return getServer().getOnlinePlayers().stream()
                            .map(Player::getName)
                            .filter(playerName -> playerName.toLowerCase(Locale.ROOT).startsWith(prefix))
                            .sorted()
                            .toList();
                }
                if (name.equals("rank")) {
                    if (args.length == 1) return List.of("gui", "list", "set", "remove", "create", "perm", "color", "prefix", "homes");
                    if (args.length == 2 && args[0].equalsIgnoreCase("perm")) {
                        var ranks = getConfig().getConfigurationSection("ranks");
                        return ranks == null ? List.of() : ranks.getKeys(false).stream().sorted().toList();
                    }
                    if (args.length == 3 && args[0].equalsIgnoreCase("perm")) return List.of("add", "remove");
                    if (args.length >= 4 && args[0].equalsIgnoreCase("perm")
                            && (args[2].equalsIgnoreCase("add") || args[2].equalsIgnoreCase("remove"))) {
                        String prefix = args.length > 4 ? args[args.length - 1] : args[3];
                        return utilityManager.suggestPermissionNodes(args[1], prefix);
                    }
                }
                return List.of();
            }
        };
        registerCommand(name, "AllInOneMC command", aliases, basic);
    }

    private String commandPermission(String name) {
        String vanillaCommand = switch (name) {
            case "adv" -> "advancement";
            case "attr" -> "attribute";
            case "bbar" -> "bossbar";
            case "clr" -> "clear";
            case "cln" -> "clone";
            case "dmg" -> "damage";
            case "dat" -> "data";
            case "dp" -> "datapack";
            case "dbg" -> "debug";
            case "dgm" -> "defaultgamemode";
            case "diff" -> "difficulty";
            case "ef" -> "effect";
            case "ench" -> "enchant";
            case "ex" -> "execute";
            case "fl" -> "fill";
            case "force" -> "forceload";
            case "fn" -> "function";
            case "gr" -> "gamerule";
            case "g" -> "give";
            case "it" -> "item";
            case "ki" -> "kill";
            case "lc" -> "locate";
            case "lt" -> "loot";
            case "mmsg" -> "msg";
            case "par" -> "particle";
            case "plc" -> "place";
            case "ps" -> "playsound";
            case "rand" -> "random";
            case "rcp" -> "recipe";
            case "rd" -> "ride";
            case "sch" -> "schedule";
            case "scb" -> "scoreboard";
            case "sb" -> "setblock";
            case "sw" -> "setworldspawn";
            case "spn" -> "spawnpoint";
            case "spec" -> "spectate";
            case "spr" -> "spreadplayers";
            case "ss" -> "stopsound";
            case "sum" -> "summon";
            case "tg" -> "tag";
            case "te" -> "team";
            case "tmc" -> "teammsg";
            case "tp" -> "teleport";
            case "trg" -> "trigger";
            case "trw" -> "tellraw";
            case "wet" -> "weather";
            case "wb" -> "worldborder";
            case "wl" -> "whitelist";
            case "tit" -> "title";
            case "tm" -> "time";
            case "w" -> "tell";
            case "r" -> "msg";
            case "o" -> "op";
            case "do" -> "deop";
            case "kk" -> "kick";
            case "ls" -> "list";
            case "st" -> "stop";
            case "sa" -> "say";
            case "rl" -> "reload";
            case "pub" -> "publish";
            case "save" -> "save-all";
            case "son" -> "save-on";
            case "soff" -> "save-off";
            case "j" -> "jfr";
            case "pf" -> "perf";
            case "tk" -> "tick";
            case "bi" -> "ban-ip";
            case "bl" -> "banlist";
            case "pd" -> "pardon";
            case "pdi" -> "pardon-ip";
            default -> null;
        };
        if (vanillaCommand != null) return "minecraft.command." + vanillaCommand;
        return switch (name) {
            case "gm" -> "minecraft.command.gamemode";
            case "settings" -> "servertoolkit.command.settings";
            case "sync" -> "servertoolkit.sync";
            case "menu" -> "servertoolkit.menu.open";
            case "modmenu" -> "servertoolkit.modmenu";
            case "atlas" -> "atlas.view";
            case "stats" -> "servertoolkit.command.stats";
            case "report" -> "atlas.report";
            case "register", "login", "logout" -> "servertoolkit.auth.use";
            case "setspawn", "fakebase", "fakore" -> "servertoolkit.admin";
            case "clanduel" -> "servertoolkit.clanduel";
            case "fly" -> "servertoolkit.fly";
            case "god" -> "servertoolkit.god";
            case "invsee", "ecsee" -> "servertoolkit.staff";
            case "rank", "ranks" -> "servertoolkit.rank.manage";
            case "setcode" -> "servertoolkit.code.create";
            case "lag" -> "servertoolkit.command.lag";
            case "crash" -> "servertoolkit.command.crash";
            case "sudo" -> "servertoolkit.sudo";
            case "control" -> "servertoolkit.control";
            case "christmasitems" -> "servertoolkit.christmas.admin";
            case "sign" -> "servertoolkit.command.sign";
            case "nick", "unnick" -> "servertoolkit.nick";
            case "prank" -> "servertoolkit.prank.toggle";
            case "ban", "punish" -> "servertoolkit.ban";
            case "banpreset", "banrank", "banhammer" -> "servertoolkit.ban.manage";
            case "vanish" -> "servertoolkit.vanish";
            case "eco" -> "servertoolkit.eco.admin";
            default -> "servertoolkit.command." + name;
        };
    }

    UtilityManager utilityManager() { return utilityManager; }
    VirtualEnderChestManager virtualEnderChestManager() { return virtualEnderChestManager; }
    SettingsManager settingsManager() { return settingsManager; }
    CombatStatsManager combatStatsManager() { return combatStatsManager; }
    ClanManager clanManager() { return clanManager; }
    EconomyManager economyManager() { return economyManager; }
    MarketManager marketManager() { return marketManager; }
    NetworkSyncManager networkSyncManager() { return networkSyncManager; }
    ModerationManager moderationManager() { return moderationManager; }
    RedeemCodeManager redeemCodeManager() { return redeemCodeManager; }
    PopupMenuManager popupMenuManager() { return popupMenuManager; }
    PlaytimeManager playtimeManager() { return playtimeManager; }
    BountyManager bountyManager() { return bountyManager; }
    ContentToolsManager contentToolsManager() { return contentToolsManager; }
    ContentToolsGuiManager contentToolsGuiManager() { return contentToolsGuiManager; }
    MissingGuiManager missingGuiManager() { return missingGuiManager; }

    private String[] prepend(String first, String[] rest) {
        String[] result = new String[rest.length + 1];
        result[0] = first;
        System.arraycopy(rest, 0, result, 1, rest.length);
        return result;
    }

    private void connectToLobby(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Dieser Befehl ist nur im Spiel verfügbar.");
            return;
        }
        lobbyManager.connectToServer(player, getConfig().getString("proxy.lobby-server", "Lobby"));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        event.setJoinMessage(null);
        Player player = event.getPlayer();
        java.util.UUID offlineUuid = java.util.UUID.nameUUIDFromBytes(
                ("OfflinePlayer:" + player.getName()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (player.getUniqueId().equals(offlineUuid)) {
            net.kyori.adventure.text.Component marker = net.kyori.adventure.text.Component.text("?");
            player.playerListName(marker.append(net.kyori.adventure.text.Component.text(player.getName())));
            player.displayName(marker.append(net.kyori.adventure.text.Component.text(player.getName())));
        }
        String termsUrl = "https://roms-evgym.github.io/AllInOnemc";
        player.sendMessage(net.kyori.adventure.text.Component.text(
                "Mit dem Spielen auf diesem Server stimme ich den Nutzungsbedingungen auf ")
                .append(net.kyori.adventure.text.Component.text(termsUrl)
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.openUrl(termsUrl))));
        if (lobbyMode) {
            player.sendTitle(color(getConfig().getString("join-title", "")),
                    color(getConfig().getString("join-subtitle", "")), 10, 60, 20);
            lobbyManager.onJoin(player);
        }
        // In der Lobby wird beim Join nicht automatisch zum Spawn teleportiert.
        // Spieler sollen sich innerhalb der begrenzten Lobby frei bewegen können.
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        event.setQuitMessage(null);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        if (!lobbyMode) return; // Survival bed respawns must remain untouched.
        Location spawn = loadLocation("spawn");
        if (spawn != null) event.setRespawnLocation(spawn);
    }

    private void listHomes(Player player) {
        ConfigurationSection homes = getConfig().getConfigurationSection("named-homes." + player.getUniqueId());
        java.util.List<String> names = homes == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(homes.getKeys(false));
        if (loadLocation("homes." + player.getUniqueId()) != null && !names.contains("home")) names.add("home");
        if (names.isEmpty()) player.sendMessage(color("&7Du hast noch keine Homes. Setze eines mit &f/sethome <Name>"));
        else player.sendMessage(color("&6Deine Homes (&f" + names.size() + "/" + utilityManager.maxHomes(player) + "&6): &f" + String.join(", ", names)));
    }

    private void deleteHome(Player player, String[] args) {
        if (args.length < 1) { player.sendMessage(color("&cNutzung: /delhome <Name>")); return; }
        String name = normalizeHomeName(args[0]);
        if (name == null) { player.sendMessage(color("&cUngültiger Home-Name.")); return; }
        String path = "named-homes." + player.getUniqueId() + "." + name;
        if (getConfig().getConfigurationSection(path) == null) {
            if (name.equals("home") && loadLocation("homes." + player.getUniqueId()) != null) path = "homes." + player.getUniqueId();
            else { player.sendMessage(color("&cDieses Home gibt es nicht.")); return; }
        }
        getConfig().set(path, null); saveConfig(); player.sendMessage(color("&aHome &f" + name + " &agelöscht."));
    }

    private void randomTeleport(Player player) {
        if (lobbyMode) { player.sendMessage(color("&cRTP ist auf der Lobby deaktiviert.")); return; }
        String worldName = getConfig().getString("rtp.world", "world");
        World world = getServer().getWorld(worldName);
        if (world == null) { player.sendMessage(color("&cDie RTP-Welt &f" + worldName + " &cwurde nicht gefunden.")); return; }
        int min = Math.max(0, getConfig().getInt("rtp.min-radius", 500));
        int max = Math.max(min + 1, getConfig().getInt("rtp.max-radius", 5000));
        Location center = loadLocation("spawn");
        if (center == null || center.getWorld() != world) center = world.getSpawnLocation();
        var random = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 30; attempt++) {
            double angle = random.nextDouble(0, Math.PI * 2);
            int radius = random.nextInt(min, max + 1);
            int x = center.getBlockX() + (int) Math.round(Math.cos(angle) * radius);
            int z = center.getBlockZ() + (int) Math.round(Math.sin(angle) * radius);
            Location candidate = safeRtpLocation(world, x, z);
            if (candidate != null) {
                player.teleport(candidate);
                player.sendMessage(color("&aSicherer Zufallsort gefunden. Viel Glück!")); return;
            }
        }
        player.sendMessage(color("&cKein sicherer Ort gefunden. Versuch es gleich noch einmal."));
    }

    private Location safeRtpLocation(World world, int x, int z) {
        Location probe = new Location(world, x + 0.5, world.getMinHeight(), z + 0.5);
        if (!world.getWorldBorder().isInside(probe)) return null;
        int y = world.getHighestBlockYAt(x, z);
        if (y <= world.getMinHeight() || y + 2 >= world.getMaxHeight()) return null;
        Block floor = world.getBlockAt(x, y, z), feet = world.getBlockAt(x, y + 1, z), head = world.getBlockAt(x, y + 2, z);
        if (!floor.getType().isSolid() || feet.getType().isSolid() || head.getType().isSolid()
                || feet.isLiquid() || head.isLiquid() || floor.isLiquid()) return null;
        Material material = floor.getType();
        if (material == Material.MAGMA_BLOCK || material == Material.CACTUS || material == Material.FIRE
                || material == Material.SOUL_FIRE || material == Material.CAMPFIRE || material == Material.SOUL_CAMPFIRE) return null;
        return new Location(world, x + 0.5, y + 1, z + 0.5);
    }

    private String normalizeHomeName(String name) {
        String normalized = name.toLowerCase(Locale.ROOT);
        return normalized.matches("[a-z0-9_-]{1,16}") ? normalized : null;
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (protectedLobby()) event.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        if (protectedLobby()) event.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (protectedLobby() && event.getEntity() instanceof Player) event.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (protectedLobby()) event.setCancelled(true);
    }

    private boolean protectedLobby() {
        return lobbyMode && getConfig().getBoolean("lobby-protection", true);
    }

    private void teleportSpawn(Player player) {
        Location spawn = loadLocation("spawn");
        if (spawn == null) player.sendMessage(color("&cDer Spawn wurde noch nicht gesetzt."));
        else {
            player.teleport(spawn);
            player.sendMessage(color("&aDu bist zum Spawn teleportiert worden."));
        }
    }

    private void saveLocation(String path, Location location) {
        getConfig().set(path + ".world", location.getWorld().getName());
        getConfig().set(path + ".x", location.getX());
        getConfig().set(path + ".y", location.getY());
        getConfig().set(path + ".z", location.getZ());
        getConfig().set(path + ".yaw", location.getYaw());
        getConfig().set(path + ".pitch", location.getPitch());
        saveConfig();
    }

    private Location loadLocation(String path) {
        ConfigurationSection section = getConfig().getConfigurationSection(path);
        if (section == null) return null;
        World world = getServer().getWorld(section.getString("world", ""));
        if (world == null) return null;
        return new Location(world, section.getDouble("x"), section.getDouble("y"), section.getDouble("z"),
                (float) section.getDouble("yaw"), (float) section.getDouble("pitch"));
    }

    boolean isLobbyMode() { return lobbyMode; }
    boolean isLifestealMode() { return lifestealMode; }
    boolean isBabyMode() { return babyMode; }
    BabyModeManager babyModeManager() { return babyModeManager; }
    LifestealManager lifestealManager() { return lifestealManager; }
    Location loadSpawn() { return loadLocation("spawn"); }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}
