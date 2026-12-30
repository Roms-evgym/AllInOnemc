package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.UUID;

/** Lifesteal heart-stealing rules. Heart counts are stored in the network-synced stats.yml. */
public final class LifestealManager implements Listener {
    private static final double HEALTH_PER_HEART = 2.0D;
    private static final double MAX_HEALTH_CAP = 40.0D;
    private final ServerToolkit plugin;
    private final CombatStatsManager stats;

    public LifestealManager(ServerToolkit plugin, CombatStatsManager stats) {
        this.plugin = plugin;
        this.stats = stats;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Player player : Bukkit.getOnlinePlayers()) {
            Bukkit.getScheduler().runTask(plugin, () -> apply(player, false));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        int victimHearts = stats.hearts(victim.getUniqueId());
        int minimum = Math.max(1, plugin.getConfig().getInt("lifesteal.min-hearts", 1));
        int maximum = Math.max(minimum, plugin.getConfig().getInt("lifesteal.max-hearts", 20));
        int updatedVictim = Math.max(minimum, victimHearts - 1);
        stats.setHearts(victim.getUniqueId(), victim.getName(), updatedVictim);

        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            int killerHearts = stats.hearts(killer.getUniqueId());
            int updatedKiller = Math.min(maximum, killerHearts + 1);
            if (updatedKiller > killerHearts) {
                stats.setHearts(killer.getUniqueId(), killer.getName(), updatedKiller);
                apply(killer, false);
                AttributeInstance killerMaxHealth = killer.getAttribute(Attribute.MAX_HEALTH);
                if (killerMaxHealth != null) killer.setHealth(Math.min(killerMaxHealth.getBaseValue(), killer.getHealth() + HEALTH_PER_HEART));
                killer.sendMessage(color("&a+1 Herz! &7Du hast jetzt &c" + updatedKiller + " ❤&7."));
            } else {
                killer.sendMessage(color("&eDu hast bereits die maximale Herzanzahl erreicht."));
            }
        }
        victim.sendMessage(color("&c-1 Herz! &7Du hast jetzt &c" + updatedVictim + " ❤&7."));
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
        for (Player player : Bukkit.getOnlinePlayers()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) apply(player, false);
            });
        }
    }

    public void showHearts(Player player) {
        int hearts = stats.hearts(player.getUniqueId());
        player.sendMessage(color("&c❤ &fDeine Herzen: &c" + hearts + " &7/ &c"
                + plugin.getConfig().getInt("lifesteal.max-hearts", 20)));
    }

    private void apply(Player player, boolean heal) {
        int hearts = stats.hearts(player.getUniqueId());
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth == null) return;
        double health = Math.min(MAX_HEALTH_CAP,
                hearts * HEALTH_PER_HEART);
        maxHealth.setBaseValue(health);
        if (heal) player.setHealth(health);
        else if (player.getHealth() > health) player.setHealth(health);
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message);
    }
}
