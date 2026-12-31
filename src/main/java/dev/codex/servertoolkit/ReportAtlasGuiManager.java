package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class ReportAtlasGuiManager implements Listener {
    private final ServerToolkit plugin;
    private final ReplayManager replayManager;
    private final Map<UUID, String> pending = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> targets = new ConcurrentHashMap<>();

    ReportAtlasGuiManager(ServerToolkit plugin, ReplayManager replayManager) {
        this.plugin = plugin;
        this.replayManager = replayManager;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    void openAtlas(Player player) {
        if (!player.hasPermission("atlas.view")) {
            player.sendMessage("§cDafür hast du keine Rechte (atlas.view).");
            return;
        }
        File folder = new File(plugin.getDataFolder(), "replays");
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        if (files != null) {
            java.util.Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
            for (File file : files) {
                YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
                String id = yaml.getString("id", file.getName().replace(".yml", ""));
                String name = yaml.getString("player", "Unbekannt");
                String reason = yaml.getString("reason", "Kein Grund");
                options.add(new PopupMenuManager.MenuOption(name + " – " + id,
                        "Grund: " + reason, () -> replayManager.handleAtlas(player, new String[]{id})));
            }
        }
        if (options.isEmpty()) {
            player.sendMessage("§7Es wurden noch keine Reports gespeichert.");
            return;
        }
        options.add(new PopupMenuManager.MenuOption("Replay beenden", "Aktuelle Wiedergabe stoppen",
                () -> replayManager.handleAtlas(player, new String[]{"stop"})));
        plugin.popupMenuManager().showMenu(player, "Atlas – gespeicherte Reports",
                "Wähle einen Report aus, um das Replay anzusehen.", options);
    }

    void handleReport(Player player, String[] args) {
        if (!player.hasPermission("atlas.report")) {
            player.sendMessage("§cDafür hast du keine Rechte (atlas.report).");
            return;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("preset")) {
            openPresetManager(player);
            return;
        }
        if (args.length > 0) {
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null || target.equals(player)) {
                player.sendMessage("§cBitte gib einen anderen Spieler an, der online ist: /report <Spieler>");
                return;
            }
            openPresetSelection(player, target);
            return;
        }
        openPresetSelection(player, null);
    }

    private void openReportPlayers(Player reporter) {
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (target.equals(reporter)) continue;
            options.add(new PopupMenuManager.MenuOption(target.getName(),
                    "Report für " + target.getName() + " erstellen", () -> {
                if (!target.isOnline()) {
                    reporter.sendMessage("§cDieser Spieler ist nicht mehr online.");
                    return;
                }
                targets.put(reporter.getUniqueId(), target.getUniqueId());
                openPresetSelection(reporter, target);
            }));
        }
        if (reporter.hasPermission("atlas.report.manage")) {
            options.add(new PopupMenuManager.MenuOption("Presets verwalten",
                    "Report-Vorlagen erstellen oder löschen", () -> openPresetManager(reporter)));
        }
        if (options.isEmpty()) {
            reporter.sendMessage("§7Aktuell ist kein anderer Spieler online.");
            return;
        }
        plugin.popupMenuManager().showMenu(reporter, "Report – Spieler auswählen",
                "Wähle den Spieler aus, den du melden möchtest.", options);
    }

    private void openPresetSelection(Player reporter, Player target) {
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        var presets = plugin.getConfig().getConfigurationSection("report-presets");
        if (presets != null) {
            for (String id : presets.getKeys(false)) {
                String template = presets.getString(id + ".text", presets.getString(id, ""));
                String type = presets.getString(id + ".type", "replay");
                options.add(new PopupMenuManager.MenuOption(id + " §8[" + type.toUpperCase(Locale.ROOT) + "]", template,
                        () -> {
                            if (target == null) openReportPlayersForPreset(reporter, template, type);
                            else askForExtraText(reporter, target, template, type);
                        }));
            }
        }
        options.add(new PopupMenuManager.MenuOption("Ohne Preset",
                "Nur eigenen Text eingeben", () -> {
                    if (target == null) openReportPlayersForPreset(reporter, "", "replay");
                    else askForExtraText(reporter, target, "", "replay");
                }));
        if (reporter.hasPermission("atlas.report.manage")) {
            options.add(new PopupMenuManager.MenuOption("Presets verwalten",
                    "Vorlagen erstellen oder löschen", () -> openPresetManager(reporter)));
        }
        plugin.popupMenuManager().showMenu(reporter, "Report – Preset auswählen",
                "Wähle eine Vorlage. Danach kannst du eigenen Text ergänzen.", options);
    }

    private void openReportPlayersForPreset(Player reporter, String template, String type) {
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (target.equals(reporter)) continue;
            options.add(new PopupMenuManager.MenuOption(target.getName(),
                    "Report mit dem ausgewählten Preset erstellen", () -> {
                if (!target.isOnline()) {
                    reporter.sendMessage("§cDieser Spieler ist nicht mehr online.");
                    return;
                }
                targets.put(reporter.getUniqueId(), target.getUniqueId());
                askForExtraText(reporter, target, template, type);
            }));
        }
        if (options.isEmpty()) {
            reporter.sendMessage("§7Aktuell ist kein anderer Spieler online.");
            return;
        }
        plugin.popupMenuManager().showMenu(reporter, "Report – Spieler auswählen",
                "Preset gewählt. Wähle jetzt den Spieler aus.", options);
    }

    private void askForExtraText(Player reporter, Player target, String template, String type) {
        if (!target.isOnline()) {
            reporter.sendMessage("§cDer Spieler ist nicht mehr online.");
            return;
        }
        targets.put(reporter.getUniqueId(), target.getUniqueId());
        boolean shown = plugin.popupMenuManager().showInputDialog(reporter, "Report – Details",
                "Preset: " + (template.isBlank() ? "Keines" : template)
                        + "\nFüge zusätzliche Informationen zum Vorfall hinzu.",
                "Zusätzlicher Text", 180, input -> submitReport(reporter, target, template, type, input));
        if (!shown) {
            pending.put(reporter.getUniqueId(), "report:" + type + ":" + template);
            reporter.closeInventory();
            reporter.sendMessage("§eSchreibe zusätzliche Report-Details in den Chat.");
            reporter.sendMessage("§7Mit §c-abbrechen §7brichst du ab.");
        }
    }

    private void submitReport(Player reporter, Player target, String template, String type, String extra) {
        if (!target.isOnline()) {
            reporter.sendMessage("§cDer Spieler ist nicht mehr online.");
            return;
        }
        String text = extra == null ? "" : extra.trim();
        String reason = template == null || template.isBlank() ? text
                : text.isBlank() ? template : template + " | " + text;
        if (reason.isBlank()) reason = "Kein Grund angegeben";
        replayManager.handleReport(reporter, new String[]{target.getName(), reason, type});
        targets.remove(reporter.getUniqueId());
    }

    private void openPresetManager(Player player) {
        if (!player.hasPermission("atlas.report.manage")) {
            player.sendMessage("§cDu darfst keine Report-Presets verwalten.");
            return;
        }
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        var presets = plugin.getConfig().getConfigurationSection("report-presets");
        if (presets != null) {
            for (String id : presets.getKeys(false)) {
                String template = presets.getString(id + ".text", presets.getString(id, ""));
                String type = presets.getString(id + ".type", "replay");
                options.add(new PopupMenuManager.MenuOption("Löschen: " + id, type.toUpperCase(Locale.ROOT) + " – " + template, () -> {
                    plugin.getConfig().set("report-presets." + id, null);
                    plugin.saveConfig();
                    player.sendMessage("§aReport-Preset §e" + id + " §awurde gelöscht.");
                    openPresetManager(player);
                }));
            }
        }
        options.add(new PopupMenuManager.MenuOption("Neues Preset erstellen",
                "Preset-ID und Vorlagen-Text eingeben", () -> askPresetId(player)));
        options.add(new PopupMenuManager.MenuOption("Zurück",
                "Zurück zur Spielerauswahl", () -> openReportPlayers(player)));
        plugin.popupMenuManager().showMenu(player, "Report-Presets",
                "Vorlage auswählen, löschen oder neu erstellen.", options);
    }

    private void askPresetId(Player player) {
        boolean shown = plugin.popupMenuManager().showInputDialog(player, "Neues Report-Preset",
                "ID mit 2–24 Zeichen (a-z, 0-9, _ oder -).", "Preset-ID", 24,
                input -> {
                    String id = input == null ? "" : input.trim().toLowerCase(Locale.ROOT);
                    if (!id.matches("[a-z0-9_-]{2,24}")) {
                        player.sendMessage("§cUngültige Preset-ID.");
                        return;
                    }
                    askPresetType(player, id);
                });
        if (!shown) {
            pending.put(player.getUniqueId(), "preset-id");
            player.closeInventory();
            player.sendMessage("§eGib die Preset-ID im Chat ein.");
        }
    }

    private void askPresetType(Player player, String id) {
        List<PopupMenuManager.MenuOption> options = List.of(
                new PopupMenuManager.MenuOption("TP", "Admin wird unsichtbar zum Spieler teleportiert", () -> askPresetText(player, id, "tp")),
                new PopupMenuManager.MenuOption("Replay", "Aufgezeichnete Szene wiedergeben", () -> askPresetText(player, id, "replay"))
        );
        plugin.popupMenuManager().showMenu(player, "Atlas-Preset-Typ", "Wähle die Prüfungsart dieses Presets.", options);
    }

    private void askPresetText(Player player, String id, String type) {
        boolean shown = plugin.popupMenuManager().showInputDialog(player, "Preset-Text",
                "Dieser Text wird bei Reports mit diesem Preset vorausgefüllt.",
                "Vorlagen-Text", 140, input -> savePreset(player, id, type, input));
        if (!shown) {
            pending.put(player.getUniqueId(), "preset-text:replay:" + id);
            player.closeInventory();
            player.sendMessage("§eGib den Vorlagen-Text im Chat ein.");
        }
    }

    private void savePreset(Player player, String id, String type, String input) {
        String text = input == null ? "" : input.trim();
        if (text.isBlank() || text.length() > 140) {
            player.sendMessage("§cDer Vorlagen-Text muss 1–140 Zeichen lang sein.");
            return;
        }
        plugin.getConfig().set("report-presets." + id + ".text", text);
        plugin.getConfig().set("report-presets." + id + ".type", type);
        plugin.saveConfig();
        player.sendMessage("§aReport-Preset §e" + id + " §awurde gespeichert.");
        openPresetManager(player);
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        String action = pending.remove(event.getPlayer().getUniqueId());
        if (action == null) return;
        event.setCancelled(true);
        String input = event.getMessage().trim();
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (input.equalsIgnoreCase("-abbrechen")) {
                targets.remove(player.getUniqueId());
                player.sendMessage("§cAbgebrochen.");
            } else if (action.equals("preset-id")) {
                String id = input.toLowerCase(Locale.ROOT);
                if (!id.matches("[a-z0-9_-]{2,24}")) {
                    player.sendMessage("§cUngültige Preset-ID.");
                    return;
                }
                askPresetType(player, id);
            } else if (action.startsWith("preset-text:")) {
                String[] parts = action.split(":", 3);
                if (parts.length == 3) savePreset(player, parts[2], parts[1], input);
            } else if (action.startsWith("report:")) {
                UUID targetId = targets.get(player.getUniqueId());
                Player target = targetId == null ? null : Bukkit.getPlayer(targetId);
                if (target == null) {
                    player.sendMessage("§cDer Spieler ist nicht mehr online.");
                    return;
                }
                String[] parts = action.split(":", 3);
                if (parts.length == 3) submitReport(player, target, parts[2], parts[1], input);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
        targets.remove(event.getPlayer().getUniqueId());
    }
}
