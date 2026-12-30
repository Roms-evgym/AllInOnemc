package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.projectiles.ProjectileSource;

/** One heart unit is half a heart (1.0 Minecraft health point). */
public final class LifestealManager implements Listener {
    private static final double MAX_HEALTH_CAP = 40.0D;
    private final ServerToolkit plugin;
    private final CombatStatsManager stats;

    public LifestealManager(ServerToolkit plugin, CombatStatsManager stats) {
        this.plugin = plugin;
        this.stats = stats;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Player player : Bukkit.getOnlinePlayers()) Bukkit.getScheduler().runTask(plugin, () -> apply(player, false));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim) || event.getFinalDamage() < 1.0D) return;
        Player attacker = resolvePlayer(event.getDamager());
        if (attacker == null || attacker.equals(victim) || !attacker.getWorld().equals(victim.getWorld())) return;

        int victimUnits = stats.heartUnits(victim.getUniqueId());
        if (victimUnits <= 1) {
            attacker.sendMessage(color("&eDieser Spieler hat bereits nur noch ein halbes Herz."));
            return;
        }
        int maximum = Math.max(1, plugin.getConfig().getInt("lifesteal.max-hearts", 20) * 2);
        int attackerUnits = stats.heartUnits(attacker.getUniqueId());
        if (attackerUnits >= maximum) {
            attacker.sendMessage(color("&eDu hast bereits die maximale Herzanzahl erreicht."));
            return;
        }

        stats.setHeartUnits(victim.getUniqueId(), victim.getName(), victimUnits - 1);
        stats.setHeartUnits(attacker.getUniqueId(), attacker.getName(), attackerUnits + 1);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (victim.isOnline()) apply(victim, false);
            if (attacker.isOnline()) apply(attacker, false);
        });
        attacker.sendMessage(color("&a+½ Herz gestohlen! &7Du hast jetzt &c" + format(stats.heartUnits(attacker.getUniqueId())) + " ❤&7."));
        victim.sendMessage(color("&c-½ Herz gestohlen! &7Du hast jetzt &c" + format(stats.heartUnits(victim.getUniqueId())) + " ❤&7."));
    }

    private Player resolvePlayer(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) return player;
        }
        return null;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (event.getPlayer().isOnline()) apply(event.getPlayer(), false);
        }, 2L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (event.getPlayer().isOnline()) apply(event.getPlayer(), true);
        }, 2L);
    }

    public void refreshOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) apply(player, false);
        });
    }

    public void showHearts(Player player) {
        player.sendMessage(color("&c❤ &fDeine Herzen: &c" + format(stats.heartUnits(player.getUniqueId()))
                + " &7/ &c" + format(plugin.getConfig().getInt("lifesteal.max-hearts", 20) * 2)));
    }

    private void apply(Player player, boolean heal) {
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth == null) return;
        double health = Math.min(MAX_HEALTH_CAP, stats.heartUnits(player.getUniqueId()));
        maxHealth.setBaseValue(health);
        if (heal) player.setHealth(health);
        else if (player.getHealth() > health) player.setHealth(health);
    }

    private String format(int units) { return (units / 2) + (units % 2 == 0 ? "" : ".5"); }
    private String color(String message) { return ChatColor.translateAlternateColorCodes('&', message); }
}
