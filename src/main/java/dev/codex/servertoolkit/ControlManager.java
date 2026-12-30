package dev.codex.servertoolkit;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.block.Block;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.UUID;

final class ControlManager implements Listener {
    private final ServerToolkit plugin;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> controlledBy = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> syncingTargets = ConcurrentHashMap.newKeySet();
    private final java.util.Set<UUID> forwardedChat = ConcurrentHashMap.newKeySet();
    private final java.util.Set<UUID> forwardedCommands = ConcurrentHashMap.newKeySet();

    ControlManager(ServerToolkit plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    void handle(CommandSender sender, String[] args) {
        if (!(sender instanceof Player controller)) {
            sender.sendMessage("§cNur Spieler können /control verwenden.");
            return;
        }
        if (!controller.hasPermission("servertoolkit.control")) {
            controller.sendMessage("§cKeine Berechtigung.");
            return;
        }
        if (args.length == 0) {
            controller.sendMessage("§eNutzung: /control <Spieler> | /control inv | /control ec | /control stop");
            return;
        }
        if (args[0].equalsIgnoreCase("stop")) {
            stop(controller, "§aKontrollmodus beendet.");
            return;
        }
        Session current = sessions.get(controller.getUniqueId());
        if (args[0].equalsIgnoreCase("inv") || args[0].equalsIgnoreCase("ec")) {
            if (current == null) {
                controller.sendMessage("§cDu kontrollierst gerade niemanden. Nutze /control <Spieler>.");
                return;
            }
            Player target = Bukkit.getPlayer(current.targetId);
            if (target == null) {
                stop(controller, "§cDer Spieler ist nicht mehr online.");
                return;
            }
            Inventory inventory = args[0].equalsIgnoreCase("inv") ? target.getInventory() : target.getEnderChest();
            controller.openInventory(inventory);
            controller.sendMessage("§eDu bearbeitest jetzt " + (args[0].equalsIgnoreCase("inv") ? "das Inventar" : "die Enderchest") + " von " + target.getName() + ".");
            return;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            controller.sendMessage("§cSpieler nicht online.");
            return;
        }
        if (target.equals(controller)) {
            controller.sendMessage("§cDu kannst dich nicht selbst kontrollieren.");
            return;
        }
        if (controlledBy.containsKey(target.getUniqueId())) {
            controller.sendMessage("§cDieser Spieler wird bereits kontrolliert.");
            return;
        }
        stop(controller, null);
        Session session = new Session(target.getUniqueId(), controller.getLocation().clone());
        sessions.put(controller.getUniqueId(), session);
        controlledBy.put(target.getUniqueId(), controller.getUniqueId());
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            viewer.hidePlayer(plugin, target);
        }
        controller.sendMessage("§aKontrollmodus für §f" + target.getName() + " §aaktiv.");
        controller.sendMessage("§7/ control inv §8| §7/control ec §8| §7/control stop");
        controller.sendMessage("§7Chat und Befehle werden als Ziel ausgeführt. Bewegung wird auf das Ziel übertragen.");
        controller.openInventory(target.getInventory());
        session.followTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Player c = Bukkit.getPlayer(controller.getUniqueId());
            Player t = Bukkit.getPlayer(target.getUniqueId());
            if (c == null || t == null || !c.isOnline() || !t.isOnline()) {
                stop(controller, "§cKontrollmodus beendet: Verbindung getrennt.");
                return;
            }
            Location from = t.getLocation();
            Location to = c.getLocation();
            if (from.getWorld() == to.getWorld() && from.distanceSquared(to) > 0.01) {
                t.teleport(to);
            } else if (from.getWorld() != to.getWorld()) {
                t.teleport(to);
            }
        }, 1L, 1L);
    }

    @EventHandler
    public void onControllerMove(PlayerMoveEvent event) {
        if (!sessions.containsKey(event.getPlayer().getUniqueId())) return;
        if (event.getTo() == null) return;
        Session session = sessions.get(event.getPlayer().getUniqueId());
        Player target = Bukkit.getPlayer(session.targetId);
        if (target != null && target.isOnline()) {
            UUID targetId = target.getUniqueId();
            syncingTargets.add(targetId);
            try {
                target.teleport(event.getTo());
            } finally {
                syncingTargets.remove(targetId);
            }
        }
    }

    // Suppress input from the controlled player's own client.
    @EventHandler
    public void onControlledMove(PlayerMoveEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (!controlledBy.containsKey(id) || syncingTargets.contains(id)) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to != null && (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()
                || from.getYaw() != to.getYaw() || from.getPitch() != to.getPitch())) {
            event.setTo(from);
        }
    }

    @EventHandler
    public void onControlledChat(AsyncChatEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())
                && !forwardedChat.remove(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledCommand(PlayerCommandPreprocessEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())
                && !forwardedCommands.remove(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledInteract(PlayerInteractEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledInteractEntity(PlayerInteractEntityEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledDrop(PlayerDropItemEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledPickup(PlayerPickupItemEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledSwap(PlayerSwapHandItemsEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledHotbar(PlayerItemHeldEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledSneak(PlayerToggleSneakEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledSprint(PlayerToggleSprintEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledFlight(PlayerToggleFlightEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledAnimation(PlayerAnimationEvent event) {
        if (controlledBy.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onControlledInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && controlledBy.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onControlledInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && controlledBy.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onControlledInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && controlledBy.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onControlledDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && controlledBy.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    // Forward block breaking to the controlled player so drops, tool and permissions use their identity.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onControllerBreakBlock(BlockBreakEvent event) {
        Session session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null) return;
        event.setCancelled(true);
        Player target = Bukkit.getPlayer(session.targetId);
        if (target != null && target.isOnline()) {
            target.breakBlock(event.getBlock());
        }
    }

    // Forward ordinary block placement using the controlled player's held item and identity.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onControllerPlaceBlock(PlayerInteractEvent event) {
        Session session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null || event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK
                || event.getClickedBlock() == null || event.getBlockFace() == null) return;

        Player target = Bukkit.getPlayer(session.targetId);
        if (target == null || !target.isOnline()) return;

        ItemStack held = target.getInventory().getItemInMainHand();
        if (held == null || held.getType().isAir() || !held.getType().isBlock()) return;

        Block against = event.getClickedBlock();
        Block placed = against.getRelative(event.getBlockFace());
        if (!placed.isPassable()) return;

        event.setCancelled(true);
        BlockPlaceEvent forwarded = new BlockPlaceEvent(
                placed, placed.getState(), against, held.clone(), target, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(forwarded);
        if (forwarded.isCancelled() || !forwarded.canBuild()) return;

        placed.setType(held.getType(), true);
        if (target.getGameMode() != org.bukkit.GameMode.CREATIVE) {
            if (held.getAmount() <= 1) {
                target.getInventory().setItemInMainHand(null);
            } else {
                held.setAmount(held.getAmount() - 1);
            }
        }
    }

    @EventHandler
    public void onControllerChat(AsyncChatEvent event) {
        Session session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null) return;
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player target = Bukkit.getPlayer(session.targetId);
            if (target != null && target.isOnline()) {
                forwardedChat.add(target.getUniqueId());
                target.chat(message);
            }
        });
    }

    @EventHandler
    public void onControllerCommand(PlayerCommandPreprocessEvent event) {
        Session session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null) return;
        String message = event.getMessage();
        if (message.equalsIgnoreCase("/control stop") || message.equalsIgnoreCase("/control")) return;
        if (message.toLowerCase(java.util.Locale.ROOT).startsWith("/control inv")
                || message.toLowerCase(java.util.Locale.ROOT).startsWith("/control ec")) return;
        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player target = Bukkit.getPlayer(session.targetId);
            if (target == null || !target.isOnline()) {
                stop(event.getPlayer(), "§cKontrollmodus beendet: Spieler offline.");
                return;
            }
            String command = message.substring(1);
            forwardedCommands.add(target.getUniqueId());
            target.performCommand(command);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player viewer = event.getPlayer();
        for (UUID targetId : controlledBy.keySet()) {
            Player target = Bukkit.getPlayer(targetId);
            if (target != null && target.isOnline() && !target.equals(viewer)) {
                viewer.hidePlayer(plugin, target);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (sessions.containsKey(id)) stop(event.getPlayer(), null);
        UUID controllerId = controlledBy.get(id);
        if (controllerId != null) {
            Player controller = Bukkit.getPlayer(controllerId);
            if (controller != null) stop(controller, "§cKontrollmodus beendet: Zielspieler hat den Server verlassen.");
            else controlledBy.remove(id);
        }
    }

    void shutdown() {
        for (UUID id : java.util.Set.copyOf(sessions.keySet())) {
            Player controller = Bukkit.getPlayer(id);
            if (controller != null) stop(controller, null);
        }
    }

    private void stop(Player controller, String message) {
        Session session = sessions.remove(controller.getUniqueId());
        if (session == null) {
            if (message != null) controller.sendMessage(message);
            return;
        }
        if (session.followTask != null) session.followTask.cancel();
        controlledBy.remove(session.targetId);
        Player target = Bukkit.getPlayer(session.targetId);
        if (target != null && target.isOnline()) {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                viewer.showPlayer(plugin, target);
            }
        }
        controller.closeInventory();
        if (message != null) controller.sendMessage(message);
    }

    private static final class Session {
        final UUID targetId;
        final Location originalLocation;
        BukkitTask followTask;
        Session(UUID targetId, Location originalLocation) {
            this.targetId = targetId;
            this.originalLocation = originalLocation;
        }
    }
}
