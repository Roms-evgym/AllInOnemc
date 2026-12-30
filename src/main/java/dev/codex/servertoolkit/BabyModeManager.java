package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.block.Action;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BabyModeManager implements Listener {
    private enum Role { BABY, ADULT, SPECTATOR }
    private final ServerToolkit plugin;
    private final BabyWorldGenerator worldGenerator;
    private final NamespacedKey machineKey;
    private final NamespacedKey machineDisplayKey;
    private final Map<UUID, Role> roles = new HashMap<>();
    private final Set<UUID> eliminated = new HashSet<>();
    private final Map<UUID, UUID> machines = new HashMap<>();
    private int maxPlayers = 8;
    private String roomId = "default";
    private boolean roundStarted;
    private boolean roundFinished;
    private int timerTask = -1;
    private int secondsLeft;

    public BabyModeManager(ServerToolkit plugin) {
        this.plugin = plugin;
        this.worldGenerator = new BabyWorldGenerator(plugin);
        this.worldGenerator.generateIfNeeded();
        this.machineKey = new NamespacedKey(plugin, "baby_washing_machine");
        this.machineDisplayKey = new NamespacedKey(plugin, "baby_machine_display");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::checkLobby, 20L, 20L);
    }

    public void networkJoin(UUID playerId, String incomingRoomId, int incomingMax, boolean running) {
        if (!plugin.isBabyMode()) return;
        this.roomId = incomingRoomId == null ? "default" : incomingRoomId;
        this.maxPlayers = Math.max(2, Math.min(32, incomingMax));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player player = Bukkit.getPlayer(playerId);
            if (player == null || !player.isOnline()) return;
            if (running || roundStarted) {
                roles.put(playerId, Role.SPECTATOR);
                teleportArena(player);
                makeSpectator(player);
                player.sendMessage(color("&eDie Runde läuft bereits. Du schaust als Spectator zu."));
            } else {
                roles.putIfAbsent(playerId, null);
                openRoleMenu(player);
                teleportLobby(player);
            }
            checkLobby();
        }, 10L);
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        if (!plugin.isBabyMode()) return;
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            if (roundStarted) {
                teleportArena(player);
                roles.put(player.getUniqueId(), Role.SPECTATOR);
                makeSpectator(player);
                player.sendMessage(color("&eDie Runde läuft bereits. Du schaust als Spectator zu."));
            } else {
                teleportLobby(player);
                openRoleMenu(player);
            }
        }, 2L);
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        if (!plugin.isBabyMode()) return;
        roles.remove(event.getPlayer().getUniqueId());
        eliminated.remove(event.getPlayer().getUniqueId());
        checkResult();
    }

    private void teleportLobby(Player player) {
        player.teleport(worldGenerator.lobbySpawn());
        player.setGameMode(GameMode.ADVENTURE);
        player.setHealth(Math.max(1.0, player.getMaxHealth()));
        player.setFoodLevel(20);
        player.setSaturation(20f);
    }

    private void teleportArena(Player player) {
        player.teleport(worldGenerator.arenaSpawn());
    }

    public void reopenRoleMenu(Player player) {
        if (roundStarted || roundFinished) { makeSpectator(player); return; }
        openRoleMenu(player);
    }

    private void openRoleMenu(Player player) {
        Inventory inv = Bukkit.createInventory(new RoleHolder(), 9, ChatColor.DARK_PURPLE + "BABY – Rolle wählen");
        inv.setItem(2, named(Material.TOTEM_OF_UNDYING, "&d&lBABY", "&7Versuche zu sterben!", "&eKlicken zum Auswählen"));
        inv.setItem(6, named(Material.GOLDEN_APPLE, "&6&lERWACHSENER", "&7Rette die Babys!", "&eKlicken zum Auswählen"));
        player.openInventory(inv);
    }

    private ItemStack named(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        meta.setLore(java.util.Arrays.stream(lore).map(this::color).toList());
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler public void onRoleClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof RoleHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getCurrentItem() == null) return;
        Role role = event.getSlot() == 2 ? Role.BABY : event.getSlot() == 6 ? Role.ADULT : null;
        if (role == null) return;
        if (roundStarted) { player.closeInventory(); makeSpectator(player); return; }
        roles.put(player.getUniqueId(), role);
        player.closeInventory();
        player.sendMessage(color(role == Role.BABY ? "&dDu bist ein BABY! Versuche zu sterben." : "&6Du bist ERWACHSEN! Rette die Babys."));
        checkLobby();
    }


    public void handleCommand(Player player, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("role")) {
            if (roundStarted) {
                makeSpectator(player);
                player.sendMessage(color("&eDie Runde läuft. Du bist Zuschauer."));
            } else openRoleMenu(player);
            return;
        }
        if (args[0].equalsIgnoreCase("start")) {
            if (!player.isOp() && !player.hasPermission("servertoolkit.baby.admin")) {
                player.sendMessage(color("&cDafür hast du keine Rechte."));
                return;
            }
            startRound();
            return;
        }
        player.sendMessage(color("&e/baby role &7- Rolle auswählen"));
    }

    private void checkLobby() {
        if (!plugin.isBabyMode() || roundStarted || roundFinished) return;
        long selected = roles.values().stream().filter(r -> r == Role.BABY || r == Role.ADULT).count();
        if (selected < maxPlayers) return;
        long babies = roles.values().stream().filter(r -> r == Role.BABY).count();
        long adults = roles.values().stream().filter(r -> r == Role.ADULT).count();
        if (babies == 0 || adults == 0) {
            for (Player p : Bukkit.getOnlinePlayers()) p.sendMessage(color("&cEs muss mindestens ein Baby und ein Erwachsener ausgewählt sein."));
            return;
        }
        startRound();
    }

    public void startRoundFromProxy(String incomingRoomId) {
        if (incomingRoomId == null || !incomingRoomId.equals(roomId)) return;
        startRound();
    }

    private void startRound() {
        if (roundStarted || roundFinished) return;
        long babiesReady = roles.values().stream().filter(r -> r == Role.BABY).count();
        long adultsReady = roles.values().stream().filter(r -> r == Role.ADULT).count();
        if (babiesReady == 0 || adultsReady == 0) {
            for (Player player : Bukkit.getOnlinePlayers())
                player.sendMessage(color("&cZum Start wird mindestens ein Baby und ein Erwachsener benötigt. Wähle zuerst deine Rolle."));
            return;
        }
        roundStarted = true;
        Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier != null && plugin.networkSyncManager() != null)
            plugin.networkSyncManager().publishBabyRunning(carrier, roomId);
        secondsLeft = Math.max(30, plugin.getConfig().getInt("baby.round-seconds", 180));
        for (Player player : Bukkit.getOnlinePlayers()) {
            Role role = roles.get(player.getUniqueId());
            if (role == Role.BABY || role == Role.ADULT) teleportArena(player);
            if (role == Role.BABY) {
                player.setGameMode(GameMode.SURVIVAL);
                player.setHealth(player.getMaxHealth());
                giveWashingMachine(player);
            } else if (role == Role.ADULT) {
                player.setGameMode(GameMode.SURVIVAL);
                player.getInventory().addItem(new ItemStack(Material.GOLDEN_APPLE, 8));
            } else makeSpectator(player);
        }
        for (Player player : Bukkit.getOnlinePlayers()) player.sendTitle(color("&d&lBABY!"), color("&7Runde gestartet!"), 10, 50, 10);
        timerTask = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            if (roundFinished) return;
            secondsLeft--;
            for (Player player : Bukkit.getOnlinePlayers()) player.sendActionBar(color("&dBABY &7| &e" + secondsLeft + "s"));
            if (secondsLeft <= 0) finishRound(true);
        }, 20L, 20L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        if (!plugin.isBabyMode() || !roundStarted || roundFinished) return;
        Player player = event.getEntity();
        Role role = roles.get(player.getUniqueId());
        if (role != Role.BABY && role != Role.ADULT) return;
        eliminated.add(player.getUniqueId());
        event.setDeathMessage(null);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || roundFinished) return;
            player.spigot().respawn();
            makeSpectator(player);
            checkResult();
        }, 1L);
    }

    @EventHandler public void onRespawn(PlayerRespawnEvent event) {
        if (!plugin.isBabyMode() || !roundStarted) return;
        event.setRespawnLocation(worldGenerator.arenaSpawn());
        Bukkit.getScheduler().runTaskLater(plugin, () -> makeSpectator(event.getPlayer()), 1L);
    }

    private void checkResult() {
        if (!roundStarted || roundFinished) return;
        long aliveBabies = roles.entrySet().stream().filter(e -> e.getValue() == Role.BABY && !eliminated.contains(e.getKey())).count();
        long aliveAdults = roles.entrySet().stream().filter(e -> e.getValue() == Role.ADULT && !eliminated.contains(e.getKey())).count();
        if (aliveBabies == 0) finishRound(false); // Babies achieved their goal.
        else if (aliveAdults == 0) finishRound(false);
    }

    private void finishRound(boolean adultsWin) {
        if (roundFinished) return;
        roundFinished = true;
        roundStarted = false;
        if (timerTask != -1) Bukkit.getScheduler().cancelTask(timerTask);
        boolean babiesWin = !adultsWin;
        for (Map.Entry<UUID, Role> entry : roles.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (entry.getValue() != Role.BABY && entry.getValue() != Role.ADULT) continue;
            boolean winner = (babiesWin && entry.getValue() == Role.BABY) || (adultsWin && entry.getValue() == Role.ADULT);
            plugin.combatStatsManager().addBabyScore(entry.getKey(), player == null ? "Unknown" : player.getName(), winner ? 1 : -1);
            if (player != null) {
                player.sendTitle(color(winner ? "&a&lGEWONNEN!" : "&c&lVERLOREN!"), color("&7BabyScore " + (winner ? "+1" : "-1")), 10, 70, 20);
                player.setGameMode(GameMode.ADVENTURE);
                teleportLobby(player);
            }
        }
        for (Player player : Bukkit.getOnlinePlayers()) player.sendMessage(color(babiesWin ? "&dDie Babys haben gewonnen!" : "&6Die Erwachsenen haben gewonnen!"));
        Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier != null && plugin.networkSyncManager() != null)
            plugin.networkSyncManager().publishBabyFinished(carrier, roomId);
        roles.clear();
        eliminated.clear();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            roundFinished = false;
            for (Player player : Bukkit.getOnlinePlayers()) openRoleMenu(player);
        }, 100L);
    }

    private void makeSpectator(Player player) {
        if (roundStarted && !player.getWorld().equals(worldGenerator.arenaWorld())) player.teleport(worldGenerator.arenaSpawn());
        player.setGameMode(GameMode.SPECTATOR);
        Player target = Bukkit.getOnlinePlayers().stream().filter(p -> p != player && (roles.get(p.getUniqueId()) == Role.BABY || roles.get(p.getUniqueId()) == Role.ADULT)
                && !eliminated.contains(p.getUniqueId())).findFirst().orElse(null);
        if (target != null) player.setSpectatorTarget(target);
    }

    private ItemStack washingMachineItem() {
        ItemStack item = new ItemStack(Material.DISPENSER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&b&lWaschmaschine"));
        meta.setLore(java.util.List.of(color("&7Ein BABY-Spezialblock"), color("&eNur für Babys")));
        meta.setCustomModelData(10001);
        meta.getPersistentDataContainer().set(machineKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private void giveWashingMachine(Player player) {
        if (roles.get(player.getUniqueId()) != Role.BABY) return;
        player.getInventory().addItem(washingMachineItem());
    }

    @EventHandler public void onMachinePlace(PlayerInteractEvent event) {
        if (!plugin.isBabyMode() || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getItem() == null) return;
        ItemStack held = event.getItem();
        if (!held.hasItemMeta() || !held.getItemMeta().getPersistentDataContainer().has(machineKey, PersistentDataType.BYTE)) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (roles.get(player.getUniqueId()) != Role.BABY) {
            player.sendMessage(color("&cNur Babys dürfen die Waschmaschine platzieren."));
            return;
        }
        var target = event.getClickedBlock().getRelative(event.getBlockFace());
        if (!target.getType().isAir()) { player.sendMessage(color("&cHier ist kein Platz.")); return; }
        var location = target.getLocation().add(0.5, 0, 0.5);
        ItemDisplay display = location.getWorld().spawn(location, ItemDisplay.class, entity -> {
            entity.setItemStack(washingMachineItem());
            entity.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.FIXED);
            entity.setPersistent(true);
            entity.setGravity(false);
        });
        Interaction hitbox = location.getWorld().spawn(location, Interaction.class, entity -> {
            entity.setInteractionWidth(0.95f);
            entity.setInteractionHeight(1.0f);
            entity.setResponsive(true);
            entity.setPersistent(true);
            entity.getPersistentDataContainer().set(machineKey, PersistentDataType.BYTE, (byte) 1);
            entity.getPersistentDataContainer().set(machineDisplayKey, PersistentDataType.STRING, display.getUniqueId().toString());
        });
        machines.put(hitbox.getUniqueId(), display.getUniqueId());
        if (held.getAmount() > 1) held.setAmount(held.getAmount() - 1);
        else player.getInventory().setItemInMainHand(null);
        player.sendMessage(color("&aWaschmaschine platziert."));
    }

    @EventHandler public void onMachineUse(PlayerInteractAtEntityEvent event) {
        Player player = event.getPlayer();
        if (event.getRightClicked() instanceof Player baby) {
            if (roles.get(player.getUniqueId()) == Role.ADULT && roles.get(baby.getUniqueId()) == Role.BABY
                    && player.getInventory().getItemInMainHand().getType() == Material.GOLDEN_APPLE
                    && !eliminated.contains(baby.getUniqueId())) {
                event.setCancelled(true);
                ItemStack held = player.getInventory().getItemInMainHand();
                if (held.getAmount() > 1) held.setAmount(held.getAmount() - 1);
                else player.getInventory().setItemInMainHand(null);
                baby.setHealth(Math.min(baby.getMaxHealth(), baby.getHealth() + 6.0));
                baby.sendMessage(color("&aDu wurdest gerettet!"));
                player.sendMessage(color("&aDu hast ein Baby gerettet!"));
            }
            return;
        }
        if (!(event.getRightClicked() instanceof Interaction hitbox)
                || !hitbox.getPersistentDataContainer().has(machineKey, PersistentDataType.BYTE)) return;
        event.setCancelled(true);
        if (roles.get(player.getUniqueId()) != Role.BABY) {
            player.sendMessage(color("&cNur Babys dürfen diese Waschmaschine benutzen."));
            return;
        }
        Inventory inv = Bukkit.createInventory(null, 9, ChatColor.AQUA + "Waschmaschine");
        inv.setItem(4, named(Material.WATER_BUCKET, "&b&lWaschgang", "&7Die Waschmaschine läuft..."));
        player.openInventory(inv);
    }

    private String color(String value) { return ChatColor.translateAlternateColorCodes('&', value); }
    private static final class RoleHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
}
