package dev.codex.servertoolkit;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class ControlManager implements Listener {
    private final ServerToolkit plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, UUID> controlledBy = new HashMap<>();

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
        if (target != null && target.isOnline()) target.teleport(event.getTo());
    }

    @EventHandler
    public void onControllerChat(AsyncChatEvent event) {
        Session session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null) return;
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player target = Bukkit.getPlayer(session.targetId);
            if (target != null && target.isOnline()) target.chat(message);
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
            target.performCommand(command);
        });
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
