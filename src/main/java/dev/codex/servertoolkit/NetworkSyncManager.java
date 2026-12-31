package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import java.io.*;
import java.math.BigDecimal;
import java.util.Base64;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Bridges persistent player data and transferable survival state through AllInOneBungee. */
public final class NetworkSyncManager implements Listener, PluginMessageListener {
    public static final String CHANNEL = "allinone:sync";
    private static final int MAX_STATE_BYTES = 22000;
    private final ServerToolkit plugin;

    public NetworkSyncManager(ServerToolkit plugin) {
        this.plugin = plugin;
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin, CHANNEL, this);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info("AllInOne network sync bridge enabled on channel " + CHANNEL);
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player player = event.getPlayer();
            if (!player.isOnline()) return;
            sendHello(player);
            send(player, out -> { out.writeUTF("STATE_REQUEST"); out.writeUTF(player.getUniqueId().toString()); out.writeUTF(modeKey()); });
            publishAllShared();
        }, 40L);
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof org.bukkit.inventory.InventoryHolder
                && player.getOpenInventory().getTopInventory().getHolder() != null) {
            // Closing first ensures an open virtual enderchest has been persisted.
            player.closeInventory();
        }
        publishState(player);
    }



    public void publishGlobalChat(Player player, String message) {
        if (player == null || !player.isOnline() || message == null || message.isBlank() || message.length() > 2000) return;
        send(player, out -> { out.writeUTF("GLOBAL_CHAT"); out.writeUTF(player.getUniqueId().toString());
            out.writeUTF(player.getName()); out.writeUTF(message); });
    }

    public void publishChannelChat(Player player, String channelName, String message) {
        if (player == null || !player.isOnline() || channelName == null || channelName.isBlank()
                || channelName.length() > 64 || message == null || message.isBlank() || message.length() > 2000) return;
        send(player, out -> { out.writeUTF("CHANNEL_CHAT"); out.writeUTF(player.getUniqueId().toString());
            out.writeUTF(channelName); out.writeUTF(message); });
    }

    public void publishBabyRunning(Player carrier, String roomId) {
        if (carrier == null || !carrier.isOnline() || roomId == null) return;
        send(carrier, out -> { out.writeUTF("BABY_RUNNING"); out.writeUTF(roomId); });
    }
    public void publishBabyFinished(Player carrier, String roomId) {
        if (carrier == null || !carrier.isOnline() || roomId == null) return;
        send(carrier, out -> { out.writeUTF("BABY_FINISHED"); out.writeUTF(roomId); });
    }

    public void publishRank(Player carrier, UUID target, String rank) {
        if (carrier == null || !carrier.isOnline() || target == null || rank == null) return;
        send(carrier, out -> { out.writeUTF("RANK_SET"); out.writeUTF(target.toString()); out.writeUTF(rank); });
    }

    public void publishMoney(Player carrier, UUID target, BigDecimal amount) {
        if (carrier == null || !carrier.isOnline() || target == null || amount == null || amount.signum() < 0) return;
        send(carrier, out -> { out.writeUTF("MONEY_SET"); out.writeUTF(target.toString()); out.writeUTF(amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()); });
    }

    public void manualSync(Player player, String type, String source, String target) {
        if (player == null || !player.isOnline()) return;
        send(player, out -> { out.writeUTF("MANUAL_SYNC"); out.writeUTF(type); out.writeUTF(source); out.writeUTF(target); });
    }

    public void publishShared(String type, String payload) {
        if (payload == null || payload.isBlank() || payload.trim().equals("{}")) return;
        try {
            String encoded = encodeShared(payload);
            if (encoded.length() > 30000) {
                plugin.getLogger().warning("Shared sync snapshot too large for " + type + ".");
                return;
            }
            Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
            if (carrier == null) return;
            send(carrier, out -> { out.writeUTF("SHARED_UPDATE"); out.writeUTF(type); out.writeUTF(encoded); });
        } catch (IOException ex) { plugin.getLogger().warning("Could not compress shared sync data: " + ex.getMessage()); }
    }

    private void publishAllShared() {
        // Rank definitions are seeded explicitly with /sync ranksettings; do not let
        // a default lobby configuration overwrite a customized survival setup.
        publishShared("codes", exportShared("codes"));
        publishShared("clan", exportShared("clan"));
        publishShared("settings", exportShared("settings"));
    }

    private String encodeShared(String value) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    private String decodeShared(String value) throws IOException {
        byte[] compressed = Base64.getDecoder().decode(value);
        if (compressed.length > 22000) throw new IOException("compressed shared data too large");
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            gzip.transferTo(bytes);
            if (bytes.size() > 2_000_000) throw new IOException("expanded shared data too large");
            return bytes.toString(java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private String exportShared(String type) {
        return switch (type) {
            case "ranksettings" -> plugin.utilityManager().exportRankSettings();
            case "codes" -> plugin.redeemCodeManager().exportData();
            case "clan" -> plugin.clanManager().exportData();
            case "settings" -> plugin.settingsManager().exportData();
            case "stats" -> plugin.combatStatsManager().exportData();
            default -> null;
        };
    }

    private void importShared(String type, String payload) throws Exception {
        switch (type) {
            case "ranksettings" -> plugin.utilityManager().importRankSettings(payload);
            case "codes" -> plugin.redeemCodeManager().importData(payload);
            case "clan" -> plugin.clanManager().importData(payload);
            case "settings" -> plugin.settingsManager().importData(payload);
            case "stats" -> plugin.combatStatsManager().importData(payload);
            default -> throw new IOException("unknown shared data type");
        }
    }

    public void publish(Player player) {
        if (player == null || !player.isOnline()) return;
        sendPlayerPacket(player, "UPDATE");
    }
    private void sendHello(Player player) {
        if (player != null && player.isOnline()) sendPlayerPacket(player, "HELLO");
    }
    private void sendPlayerPacket(Player player, String operation) {
        send(player, out -> {
            out.writeUTF(operation); out.writeUTF(player.getUniqueId().toString());
            out.writeUTF(plugin.utilityManager().rankId(player));
            out.writeUTF(plugin.economyManager().balance(player.getUniqueId()).toPlainString());
        });
    }

    private String modeKey() {
        if (plugin.isLobbyMode()) return "lobby";
        if (plugin.isBabyMode()) return "baby";
        return plugin.isLifestealMode() ? "lifesteal" : "survival";
    }

    private void publishState(Player player) {
        try {
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            try (BukkitObjectOutputStream out = new BukkitObjectOutputStream(new GZIPOutputStream(raw))) {
                out.writeObject(player.getInventory().getStorageContents());
                out.writeObject(player.getInventory().getArmorContents());
                out.writeObject(player.getInventory().getItemInOffHand());
                out.writeObject(player.getEnderChest().getContents());
                out.writeObject(plugin.virtualEnderChestManager().contents(player.getUniqueId()));
                Location location = player.getLocation();
                out.writeUTF(location.getWorld() == null ? "" : location.getWorld().getName());
                out.writeDouble(location.getX()); out.writeDouble(location.getY()); out.writeDouble(location.getZ());
                out.writeFloat(location.getYaw()); out.writeFloat(location.getPitch());
                out.writeInt(player.getLevel()); out.writeFloat(player.getExp()); out.writeInt(player.getTotalExperience());
                out.writeInt(player.getFoodLevel()); out.writeFloat(player.getSaturation());
                out.writeDouble(player.getHealth());
            }
            byte[] compressed = raw.toByteArray();
            if (compressed.length > MAX_STATE_BYTES) {
                plugin.getLogger().warning("Player state too large to sync for " + player.getName() + " (" + compressed.length + " bytes).");
                return;
            }
            String encoded = Base64.getEncoder().encodeToString(compressed);
            send(player, out -> { out.writeUTF("STATE_SET"); out.writeUTF(player.getUniqueId().toString()); out.writeUTF(modeKey()); out.writeUTF(encoded); });
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not serialize cross-server state for " + player.getName() + ": " + ex.getMessage());
        }
    }

    private void applyState(Player player, String encoded) throws Exception {
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (bytes.length > MAX_STATE_BYTES) throw new IOException("state payload exceeds limit");
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
            ItemStack[] storage = (ItemStack[]) in.readObject();
            ItemStack[] armor = (ItemStack[]) in.readObject();
            ItemStack offhand = (ItemStack) in.readObject();
            ItemStack[] ender = (ItemStack[]) in.readObject();
            ItemStack[] virtualEnder = (ItemStack[]) in.readObject();
            String worldName = in.readUTF();
            double x = in.readDouble(), y = in.readDouble(), z = in.readDouble();
            float yaw = in.readFloat(), pitch = in.readFloat();
            int level = in.readInt(); float exp = in.readFloat(); int totalExp = in.readInt();
            int food = in.readInt(); float saturation = in.readFloat(); double health = in.readDouble();
            if (in.available() != 0 || storage.length > 41 || armor.length > 4 || ender.length > 27 || virtualEnder.length > 54
                    || !Float.isFinite(exp) || exp < 0 || exp > 1 || food < 0 || food > 20
                    || !Double.isFinite(health) || health <= 0) throw new IOException("invalid state fields");
            player.getInventory().setStorageContents(storage);
            player.getInventory().setArmorContents(armor);
            player.getInventory().setItemInOffHand(offhand);
            player.getEnderChest().setContents(ender);
            plugin.virtualEnderChestManager().setContents(player.getUniqueId(), virtualEnder);
            player.setLevel(Math.max(0, level)); player.setExp(exp); player.setTotalExperience(Math.max(0, totalExp));
            player.setFoodLevel(food); player.setSaturation(Math.max(0, saturation));
            player.setHealth(Math.min(player.getMaxHealth(), health));
            World world = Bukkit.getWorld(worldName);
            if (world != null && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z))
                player.teleport(new Location(world, x, y, z, yaw, pitch));
            player.sendMessage("§aDeine Spielerdaten wurden netzwerkweit synchronisiert.");
        }
    }

    public void publishNick(Player player, String nick, String rankId, String skinName) {
        if (player == null || !player.isOnline() || nick == null || rankId == null || skinName == null) return;
        send(player, out -> { out.writeUTF("NICK_SET"); out.writeUTF(player.getUniqueId().toString()); out.writeUTF(nick); out.writeUTF(rankId); out.writeUTF(skinName); });
    }
    public void publishPrank(Player player, boolean enabled) {
        if (player == null || !player.isOnline()) return;
        send(player, out -> { out.writeUTF("PRANK_SET"); out.writeUTF(player.getUniqueId().toString()); out.writeBoolean(enabled); });
    }
    public void clearNick(Player player) {
        if (player == null || !player.isOnline()) return;
        send(player, out -> { out.writeUTF("NICK_CLEAR"); out.writeUTF(player.getUniqueId().toString()); });
    }
    public void addPlaytime(Player player, long seconds) {
        if (player == null || !player.isOnline() || seconds < 1) return;
        send(player, out -> { out.writeUTF("PLAYTIME_ADD"); out.writeUTF(player.getUniqueId().toString()); out.writeLong(seconds); });
    }
    public void addBounty(Player payer, UUID target, double amount) {
        if (payer == null || !payer.isOnline() || target == null || amount <= 0 || !Double.isFinite(amount)) return;
        send(payer, out -> { out.writeUTF("BOUNTY_ADD"); out.writeUTF(target.toString()); out.writeDouble(amount); });
    }
    public void claimBounty(Player hunter, UUID target) {
        if (hunter == null || !hunter.isOnline() || target == null || target.equals(hunter.getUniqueId())) return;
        send(hunter, out -> { out.writeUTF("BOUNTY_CLAIM"); out.writeUTF(target.toString()); out.writeUTF(hunter.getUniqueId().toString()); });
    }

    private void send(Player carrier, PacketWriter writer) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(bytes);
            writer.write(out); out.flush(); carrier.sendPluginMessage(plugin, CHANNEL, bytes.toByteArray());
        } catch (IOException ex) { plugin.getLogger().warning("Could not send network sync packet: " + ex.getMessage()); }
    }

    @Override public void onPluginMessageReceived(String channel, Player carrier, byte[] message) {
        if (!CHANNEL.equals(channel) || message == null || message.length > 32767) return;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String operation = in.readUTF();

            if ("TPA_TELEPORT".equals(operation)) {
                UUID travelerId = UUID.fromString(in.readUTF());
                UUID destinationId = UUID.fromString(in.readUTF());
                if (in.available() != 0) return;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    Player traveler = Bukkit.getPlayer(travelerId);
                    Player destination = Bukkit.getPlayer(destinationId);
                    if (traveler != null && destination != null) {
                        traveler.teleport(destination.getLocation());
                        traveler.sendMessage("§aDu wurdest zum Spieler §f" + destination.getName() + " §ateleportiert.");
                    }
                }, 20L);
                return;
            }
            if ("BABY_JOIN".equals(operation)) {
                UUID playerId = UUID.fromString(in.readUTF());
                String roomId = in.readUTF();
                String ownerId = in.readUTF();
                int maxPlayers = in.readInt();
                boolean running = in.readBoolean();
                if (in.available() != 0 || roomId.length() > 64
                        || ownerId.length() > 64 || maxPlayers < 2 || maxPlayers > 32) return;
                if (plugin.babyModeManager() != null)
                    plugin.babyModeManager().networkJoin(playerId, roomId, maxPlayers, running);
                return;
            }
            if ("BABY_START".equals(operation)) {
                String roomId = in.readUTF();
                if (in.available() != 0 || roomId.length() > 64) return;
                if (plugin.babyModeManager() != null) plugin.babyModeManager().startRoundFromProxy(roomId);
                return;
            }
            if ("BABY_ROLE".equals(operation)) {
                UUID playerId = UUID.fromString(in.readUTF());
                if (in.available() != 0) return;
                Player target = Bukkit.getPlayer(playerId);
                if (target != null && plugin.babyModeManager() != null)
                    plugin.babyModeManager().reopenRoleMenu(target);
                return;
            }

            if ("SYNC_EXPORT_REQUEST".equals(operation)) {
                String type = in.readUTF(); String target = in.readUTF();
                if (in.available() != 0 || !type.matches("ranksettings|codes|clan|settings|stats")
                        || !target.matches("[A-Za-z0-9_-]{1,32}")) return;
                String raw = exportShared(type);
                if (raw == null) return;
                String payload = encodeShared(raw);
                if (payload.length() > 30000) return;
                send(carrier, out -> { out.writeUTF("SYNC_EXPORT_DATA"); out.writeUTF(type); out.writeUTF(target); out.writeUTF(payload); });
                return;
            }
            if ("SYNC_IMPORT".equals(operation)) {
                String type = in.readUTF(); String payload = in.readUTF();
                if (in.available() != 0 || payload.length() > 30000
                        || !type.matches("ranksettings|codes|clan|settings|stats")) return;
                importShared(type, decodeShared(payload));
                carrier.sendMessage("§aSynchronisierte Daten übernommen: §e" + type);
                return;
            }
            if ("SYNC_FIELD".equals(operation)) {
                String type = in.readUTF(); UUID uuid = UUID.fromString(in.readUTF()); String value = in.readUTF();
                if (in.available() != 0 || value.length() > 128) return;
                switch (type) {
                    case "rank" -> {
                        if (!value.matches("[a-zA-Z0-9_-]{1,32}")) return;
                        plugin.utilityManager().applySyncedRank(uuid, value);
                    }
                    case "money" -> {
                        BigDecimal amount = new BigDecimal(value);
                        if (amount.signum() < 0 || amount.scale() > 2 || amount.precision() > 18) return;
                        plugin.economyManager().applySyncedBalance(uuid, amount);
                    }
                    case "bounty" -> {
                        double amount = Double.parseDouble(value);
                        if (!Double.isFinite(amount) || amount < 0) return;
                        plugin.bountyManager().applySynced(uuid, amount);
                    }
                    default -> { return; }
                }
                return;
            }
            if ("STATE_DATA".equals(operation)) {
                UUID targetId = UUID.fromString(in.readUTF());
                String payload = in.readUTF();
                if (in.available() != 0 || !targetId.equals(carrier.getUniqueId()) || payload.length() > 30000) return;
                applyState(carrier, payload);
                return;
            }
            if ("REQUEST_ALL".equals(operation)) {
                if (in.available() != 0) return;
                for (Player online : Bukkit.getOnlinePlayers()) publish(online);
                return;
            }
            if ("PRANK_SYNC".equals(operation)) {
                UUID targetId = UUID.fromString(in.readUTF()); boolean enabled = in.readBoolean();
                if (in.available() != 0 || !targetId.equals(carrier.getUniqueId())) return;
                plugin.contentToolsManager().applySyncedPrank(carrier, enabled); return;
            }
            if ("NICK_SYNC".equals(operation)) {
                UUID targetId = UUID.fromString(in.readUTF()); String nick = in.readUTF();
                String rankId = in.readUTF(); String skinName = in.readUTF();
                if (in.available() != 0 || !targetId.equals(carrier.getUniqueId())) return;
                plugin.contentToolsManager().applySyncedNick(carrier, nick, rankId, skinName); return;
            }
            if ("NICK_CLEAR".equals(operation)) {
                UUID targetId = UUID.fromString(in.readUTF());
                if (in.available() != 0 || !targetId.equals(carrier.getUniqueId())) return;
                plugin.contentToolsManager().clearSyncedNick(carrier); return;
            }
            if ("BOUNTY_REWARD".equals(operation)) {
                UUID hunterId = UUID.fromString(in.readUTF()); double reward = in.readDouble();
                if (reward <= 0 || !Double.isFinite(reward) || in.available() != 0) return;
                plugin.economyManager().deposit(hunterId, reward);
                Player hunter = Bukkit.getPlayer(hunterId);
                if (hunter != null) hunter.sendMessage("§aDu hast ein Kopfgeld von §e" + String.format(java.util.Locale.US, "%.2f", reward) + " Coins §aeingesammelt!");
                return;
            }
            if (!"SYNC".equals(operation)) return;
            UUID uuid = UUID.fromString(in.readUTF()); String rank = in.readUTF();
            BigDecimal balance = new BigDecimal(in.readUTF()); double bounty = in.readDouble();
            if (!rank.matches("[a-zA-Z0-9_-]{1,32}") || balance.signum() < 0 || balance.scale() > 2
                    || balance.precision() > 18 || !Double.isFinite(bounty) || bounty < 0 || in.available() != 0) return;
            plugin.utilityManager().applySyncedRank(uuid, rank);
            plugin.economyManager().applySyncedBalance(uuid, balance);
            plugin.bountyManager().applySynced(uuid, bounty);
        } catch (Exception ex) { plugin.getLogger().warning("Rejected invalid network sync packet: " + ex.getMessage()); }
    }
    @FunctionalInterface private interface PacketWriter { void write(DataOutputStream out) throws IOException; }
}
