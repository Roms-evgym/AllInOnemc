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
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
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

import java.util.List;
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
    private final Map<UUID, Integer> dyingTasks = new HashMap<>();
    private final Map<UUID, Integer> dyingSeconds = new HashMap<>();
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
        Integer dyingTask = dyingTasks.remove(event.getPlayer().getUniqueId());
        if (dyingTask != null) Bukkit.getScheduler().cancelTask(dyingTask);
        dyingSeconds.remove(event.getPlayer().getUniqueId());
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
        List<PopupMenuManager.MenuOption> options = List.of(
                new PopupMenuManager.MenuOption("§d§lBABY", "Versuche zu sterben!", () -> chooseRole(player, Role.BABY)),
                new PopupMenuManager.MenuOption("§a§lERWACHSENER", "Rette die Babys!", () -> chooseRole(player, Role.ADULT)));
        plugin.popupMenuManager().showMenu(player, "BABY – Rolle wählen", "Wähle deine Rolle durch Anklicken.", options);
    }

    private void chooseRole(Player player, Role role) {
        if (roundStarted) { makeSpectator(player); return; }
        roles.put(player.getUniqueId(), role);
        player.sendMessage(color(role == Role.BABY ? "&dDu bist ein BABY! Versuche zu sterben." : "&6Du bist ERWACHSEN! Rette die Babys."));
        checkLobby();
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
                player.sendMessage(color("&6Rette sterbende Babys mit einem Rechtsklick!"));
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

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLethalDamage(EntityDamageEvent event) {
        if (!plugin.isBabyMode() || !roundStarted || roundFinished || !(event.getEntity() instanceof Player baby)) return;
        if (roles.get(baby.getUniqueId()) != Role.BABY || eliminated.contains(baby.getUniqueId())) return;
        if (dyingTasks.containsKey(baby.getUniqueId())) { event.setCancelled(true); return; }
        if (baby.getHealth() - event.getFinalDamage() > 0.0) return;
        event.setCancelled(true);
        startDyingCountdown(baby);
    }

    private void startDyingCountdown(Player baby) {
        UUID id = baby.getUniqueId();
        dyingSeconds.put(id, 15);
        baby.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20 * 16, 0, false, false, true));
        baby.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 16, 10, false, false, false));
        baby.sendTitle(color("&c&lDU STIRBST!"), color("&eRette dich in 15 Sekunden!"), 0, 30, 5);
        for (Player adult : Bukkit.getOnlinePlayers()) if (roles.get(adult.getUniqueId()) == Role.ADULT)
            adult.sendMessage(color("&cEin Baby ist in Gefahr! Es leuchtet durch Wände. Rechtsklick zum Retten!"));
        int task = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            if (!baby.isOnline() || roundFinished || !dyingSeconds.containsKey(id)) { clearDying(id); return; }
            int left = dyingSeconds.get(id);
            baby.sendActionBar(color("&cDu stirbst in &e" + left + "s &c!"));
            if (left <= 0) {
                clearDying(id);
                eliminated.add(id);
                baby.sendTitle(color("&4&lGESTORBEN"), color("&7Du bist ausgeschieden."), 5, 35, 10);
                makeSpectator(baby);
                checkResult();
            } else dyingSeconds.put(id, left - 1);
        }, 0L, 20L);
        dyingTasks.put(id, task);
    }

    private void clearDying(UUID id) {
        Integer task = dyingTasks.remove(id);
        if (task != null) Bukkit.getScheduler().cancelTask(task);
        dyingSeconds.remove(id);
        Player player = Bukkit.getPlayer(id);
        if (player != null) { player.removePotionEffect(PotionEffectType.GLOWING); player.removePotionEffect(PotionEffectType.SLOWNESS); }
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
        for (UUID id : new HashSet<>(dyingTasks.keySet())) clearDying(id);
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

    private ItemStack babyBlock(Material base, String name, int model) {
        ItemStack item = new ItemStack(base);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&b&l" + name));
        meta.setLore(java.util.List.of(color("&7BABY-Spezialblock"), color("&eNur für Babys"), color("&7Rechtsklick zum Aktivieren")));
        meta.setCustomModelData(model);
        meta.getPersistentDataContainer().set(machineKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack washingMachineItem() { return babyBlock(Material.DISPENSER, "Waschmaschine", 10001); }

    private void giveWashingMachine(Player player) {
        if (roles.get(player.getUniqueId()) != Role.BABY) return;
        player.getInventory().addItem(
                washingMachineItem(),
                babyBlock(Material.IRON_BLOCK, "Kühlschrank", 10002),
                babyBlock(Material.WHITE_BED, "Babybett", 10003),
                babyBlock(Material.CAULDRON, "Baby-Badewanne", 10004),
                babyBlock(Material.JUKEBOX, "Spielzeugkiste", 10005),
                babyBlock(Material.SLIME_BLOCK, "Hüpfblock", 10006)
        );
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
            entity.setItemStack(held.clone());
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
                    && dyingTasks.containsKey(baby.getUniqueId()) && !eliminated.contains(baby.getUniqueId())) {
                event.setCancelled(true);
                clearDying(baby.getUniqueId());
                baby.setNoDamageTicks(40);
                baby.setFireTicks(0);
                baby.sendTitle(color("&a&lGERETTET!"), color("&7Ein Erwachsener hat dich gerettet."), 5, 35, 10);
                player.sendMessage(color("&aDu hast " + baby.getName() + " gerettet!"));
                baby.sendMessage(color("&aDu wurdest gerettet!"));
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
        List<PopupMenuManager.MenuOption> options = List.of(
                new PopupMenuManager.MenuOption("§aAktivieren", "Gerät aktivieren", () -> {
                    player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_INSIDE, 1f, 1.2f);
                    player.sendMessage(color("&bDas Gerät wurde aktiviert!"));
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 8, 0));
                }),
                new PopupMenuManager.MenuOption("§cTurbo-Modus", "Spezialmodus aktivieren", () -> {
                    player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_PISTON_EXTEND, 1f, 1f);
                    player.sendMessage(color("&dTurbo-Modus aktiviert!"));
                    player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 20 * 10, 1));
                }),
                new PopupMenuManager.MenuOption("§7Schließen", "Bedienung schließen", () -> {}));
        plugin.popupMenuManager().showMenu(player, "BABY-Gerät", "Wähle eine Funktion.", options);

    }

    @EventHandler public void onBabyDeviceClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(ChatColor.AQUA + "BABY-Gerät")) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getCurrentItem() == null) return;
        if (roles.get(player.getUniqueId()) != Role.BABY) { player.closeInventory(); return; }
        if (event.getSlot() == 10) {
            player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_INSIDE, 1f, 1.2f);
            player.sendMessage(color("&bDas Gerät wurde aktiviert!"));
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 8, 0));
        } else if (event.getSlot() == 13) {
            player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_PISTON_EXTEND, 1f, 1f);
            player.sendMessage(color("&dTurbo-Modus aktiviert!"));
            player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 20 * 10, 1));
        } else if (event.getSlot() == 16) player.closeInventory();
    }

    private String color(String value) { return ChatColor.translateAlternateColorCodes('&', value); }
    private static final class RoleHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
}
