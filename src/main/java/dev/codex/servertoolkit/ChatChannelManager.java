package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class ChatChannelManager implements Listener {
    private final ServerToolkit plugin;
    private final File file;
    private final YamlConfiguration data;

    public ChatChannelManager(ServerToolkit plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "chat-channels.yml");
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            try { file.createNewFile(); } catch (IOException ex) {
                plugin.getLogger().severe("Could not create chat-channels.yml: " + ex.getMessage());
            }
        }
        data = YamlConfiguration.loadConfiguration(file);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void handle(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("Nur Spieler können Chat-Channels verwenden."); return; }
        if (args.length == 0 || args[0].equalsIgnoreCase("gui") || args[0].equalsIgnoreCase("list")) { showMenu(player); return; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> create(player, args);
            case "invite" -> invite(player, args);
            case "accept" -> accept(player, args);
            case "leave" -> { setChannel(player, "general"); player.sendMessage(color("&eDu bist jetzt wieder im Allgemein-Channel.")); }
            default -> switchChannel(player, args[0]);
        }
    }

    private void showMenu(Player player) {
        List<PopupMenuManager.MenuOption> options = new ArrayList<>();
        addOption(options, player, "Allgemein", "general", "Öffentlicher Netzwerk-Chat");
        addOption(options, player, "Rang: " + plugin.utilityManager().rankId(player), "rank", "Nur Spieler deines Ranges");
        if (plugin.clanManager().clanKey(player.getUniqueId()) != null)
            addOption(options, player, "Clan", "clan", "Nur Mitglieder deines Clans");
        if (player.hasPermission("servertoolkit.chat.staff"))
            addOption(options, player, "Staff", "staff", "Team-Channel mit Berechtigung");
        var section = data.getConfigurationSection("channels");
        if (section != null) for (String key : section.getKeys(false)) {
            if (isMember(key, player.getUniqueId()))
                addOption(options, player, "Privat: " + data.getString("channels." + key + ".name", key),
                        "private:" + key, "Einladungsbasierter Channel");
        }
        options.add(new PopupMenuManager.MenuOption("Privaten Channel erstellen", " /chan create <Name>",
                () -> player.sendMessage(color("&e/chan create <Name>"))));
        options.add(new PopupMenuManager.MenuOption("Einladung annehmen", " /chan accept <Name>",
                () -> player.sendMessage(color("&e/chan accept <Name>"))));
        plugin.popupMenuManager().showMenu(player, "Chat-Channels", "Wähle deinen aktiven Channel.", options);
    }

    private void addOption(List<PopupMenuManager.MenuOption> options, Player player, String label, String id, String description) {
        options.add(new PopupMenuManager.MenuOption((current(player).equalsIgnoreCase(id) ? "§a✓ " : "§f") + label,
                description, () -> switchChannel(player, id)));
    }

    private void switchChannel(Player player, String requested) {
        String channel = requested.toLowerCase(Locale.ROOT);
        if (channel.equals("allgemein")) channel = "general";
        switch (channel) {
            case "general" -> setChannel(player, "general");
            case "rank", "rang" -> setChannel(player, "rank");
            case "clan" -> {
                if (plugin.clanManager().clanKey(player.getUniqueId()) == null) { player.sendMessage(color("&cDu bist in keinem Clan.")); return; }
                setChannel(player, "clan");
            }
            case "staff" -> {
                if (!player.hasPermission("servertoolkit.chat.staff")) { player.sendMessage(color("&cKein Zugriff auf den Staff-Channel.")); return; }
                setChannel(player, "staff");
            }
            default -> {
                String key = channel.startsWith("private:") ? channel.substring(8) : channel;
                if (!isMember(key, player.getUniqueId())) { player.sendMessage(color("&cUnbekannter Channel oder keine Mitgliedschaft. Nutze /chan.")); return; }
                setChannel(player, "private:" + key);
            }
        }
        player.sendMessage(color("&aAktiver Channel: &f" + displayChannel(player)));
    }

    private void create(Player player, String[] args) {
        if (args.length != 2 || !args[1].matches("[A-Za-z0-9_-]{3,16}")) {
            player.sendMessage(color("&c/chan create <Name> (3–16 Zeichen)")); return;
        }
        String key = args[1].toLowerCase(Locale.ROOT);
        if (data.isConfigurationSection("channels." + key)) { player.sendMessage(color("&cDieser Channel existiert bereits.")); return; }
        data.set("channels." + key + ".name", args[1]);
        data.set("channels." + key + ".owner", player.getUniqueId().toString());
        data.set("channels." + key + ".members", List.of(player.getUniqueId().toString()));
        setChannel(player, "private:" + key);
        player.sendMessage(color("&aPrivater Channel erstellt. Einladen: &f/chan invite <Spieler>"));
    }

    private void invite(Player player, String[] args) {
        if (args.length < 2 || args.length > 3) { player.sendMessage(color("&c/chan invite <Spieler> [Channel]")); return; }
        String current = current(player);
        String key = args.length == 3 ? args[2].toLowerCase(Locale.ROOT)
                : current.startsWith("private:") ? current.substring(8) : "";
        if (key.isEmpty() || !isOwner(key, player.getUniqueId())) { player.sendMessage(color("&cNur der Besitzer eines privaten Channels kann einladen.")); return; }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) { player.sendMessage(color("&cSpieler ist nicht online.")); return; }
        if (isMember(key, target.getUniqueId())) { player.sendMessage(color("&eDieser Spieler ist bereits Mitglied.")); return; }
        List<String> invites = new ArrayList<>(data.getStringList("invites." + target.getUniqueId()));
        if (!invites.contains(key)) invites.add(key);
        data.set("invites." + target.getUniqueId(), invites); save();
        target.sendMessage(color("&aEinladung für &f" + data.getString("channels." + key + ".name", key)
                + "&a. Annehmen: &f/chan accept " + key));
        player.sendMessage(color("&aEinladung an &f" + target.getName() + " &agesendet."));
    }

    private void accept(Player player, String[] args) {
        if (args.length != 2) { player.sendMessage(color("&c/chan accept <Name>")); return; }
        String key = args[1].toLowerCase(Locale.ROOT);
        List<String> invites = new ArrayList<>(data.getStringList("invites." + player.getUniqueId()));
        if (!data.isConfigurationSection("channels." + key) || !invites.contains(key)) {
            player.sendMessage(color("&cKeine Einladung für diesen Channel.")); return;
        }
        List<String> members = new ArrayList<>(data.getStringList("channels." + key + ".members"));
        if (!members.contains(player.getUniqueId().toString())) members.add(player.getUniqueId().toString());
        data.set("channels." + key + ".members", members);
        invites.remove(key); data.set("invites." + player.getUniqueId(), invites); save();
        setChannel(player, "private:" + key);
        player.sendMessage(color("&aDu bist dem privaten Channel beigetreten."));
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        event.setCancelled(true);
        Player sender = event.getPlayer();
        String message = event.getMessage();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!sender.isOnline()) return;
            String channel = current(sender);
            if (channel.equals("general")) {
                plugin.networkSyncManager().publishGlobalChat(sender, color("&8[&bAllgemein&8] ") + message);
                return;
            }
            List<Player> recipients = recipients(sender, channel);
            String label = channelLabel(sender, channel);
            String formatted = color("&8[&d" + label + "&8] ") + sender.getDisplayName() + color("&8: &f") + message;
            for (Player recipient : recipients) recipient.sendMessage(formatted);
        });
    }

    private List<Player> recipients(Player sender, String channel) {
        List<Player> result = new ArrayList<>();
        String senderRank = plugin.utilityManager().rankId(sender);
        String senderClan = plugin.clanManager().clanKey(sender.getUniqueId());
        String key = channel.startsWith("private:") ? channel.substring(8) : "";
        for (Player target : Bukkit.getOnlinePlayers()) {
            boolean allowed = switch (channel) {
                case "rank" -> plugin.utilityManager().rankId(target).equalsIgnoreCase(senderRank);
                case "clan" -> senderClan != null && senderClan.equals(plugin.clanManager().clanKey(target.getUniqueId()));
                case "staff" -> target.hasPermission("servertoolkit.chat.staff");
                default -> channel.startsWith("private:") && isMember(key, target.getUniqueId());
            };
            if (allowed) result.add(target);
        }
        return result;
    }

    private String channelLabel(Player player, String channel) {
        return switch (channel) {
            case "rank" -> "Rang " + plugin.utilityManager().rankId(player);
            case "clan" -> "Clan";
            case "staff" -> "Staff";
            default -> "Privat: " + data.getString("channels." + channel.substring(8) + ".name", channel.substring(8));
        };
    }

    private String displayChannel(Player player) {
        String channel = current(player);
        return switch (channel) {
            case "general" -> "Allgemein";
            case "rank" -> "Rang";
            case "clan" -> "Clan";
            case "staff" -> "Staff";
            default -> channel.startsWith("private:") ? "Privat: " + data.getString("channels." + channel.substring(8) + ".name", channel.substring(8)) : channel;
        };
    }

    private String current(Player player) { return data.getString("active." + player.getUniqueId(), "general"); }
    private void setChannel(Player player, String channel) { data.set("active." + player.getUniqueId(), channel); save(); }
    private boolean isMember(String key, UUID id) { return data.getStringList("channels." + key + ".members").contains(id.toString()); }
    private boolean isOwner(String key, UUID id) { return data.getString("channels." + key + ".owner", "").equals(id.toString()); }
    private void save() { try { data.save(file); } catch (IOException ex) { plugin.getLogger().severe("Could not save chat channels: " + ex.getMessage()); } }
    private String color(String value) { return ChatColor.translateAlternateColorCodes('&', value); }
}