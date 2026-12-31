package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/** Optional Citizens bridge. Keeps Citizens out of the compile-time dependency graph. */
final class CitizensNpcBridge {
    private CitizensNpcBridge() {}

    static boolean available() {
        Plugin citizens = Bukkit.getPluginManager().getPlugin("Citizens");
        return citizens != null && citizens.isEnabled();
    }

    private static Object registry() throws ReflectiveOperationException {
        Plugin citizens = Bukkit.getPluginManager().getPlugin("Citizens");
        if (citizens == null || !citizens.isEnabled()) throw new IllegalStateException("Citizens is not installed");
        Class<?> api = Class.forName("net.citizensnpcs.api.CitizensAPI", true, citizens.getClass().getClassLoader());
        return api.getMethod("getNPCRegistry").invoke(null);
    }

    static Created create(Location location, String skinName, String displayName) throws ReflectiveOperationException {
        Object registry = registry();
        Method create = registry.getClass().getMethod("createNPC", EntityType.class, String.class);
        Object npc = create.invoke(registry, EntityType.PLAYER, displayName);
        applySkin(npc, skinName);
        npc.getClass().getMethod("spawn", Location.class).invoke(npc, location);
        Entity entity = (Entity) npc.getClass().getMethod("getEntity").invoke(npc);
        int id = (int) npc.getClass().getMethod("getId").invoke(npc);
        return new Created(id, entity);
    }

    static Object byId(int id) throws ReflectiveOperationException {
        Object registry = registry();
        return registry.getClass().getMethod("getById", int.class).invoke(registry, id);
    }

    static Entity entity(Object npc) throws ReflectiveOperationException {
        return (Entity) npc.getClass().getMethod("getEntity").invoke(npc);
    }

    static void spawn(Object npc, Location location) throws ReflectiveOperationException {
        boolean spawned = (boolean) npc.getClass().getMethod("isSpawned").invoke(npc);
        if (!spawned) npc.getClass().getMethod("spawn", Location.class).invoke(npc, location);
    }

    static void setName(Object npc, String name) throws ReflectiveOperationException {
        npc.getClass().getMethod("setName", String.class).invoke(npc, name);
    }

    static void setSkin(Object npc, String skinName) throws ReflectiveOperationException {
        applySkin(npc, skinName);
    }

    private static void applySkin(Object npc, String skinName) throws ReflectiveOperationException {
        Plugin citizens = Bukkit.getPluginManager().getPlugin("Citizens");
        Class<?> skinTrait = Class.forName("net.citizensnpcs.trait.SkinTrait", true, citizens.getClass().getClassLoader());
        Object trait = npc.getClass().getMethod("getTrait", Class.class).invoke(npc, skinTrait);
        skinTrait.getMethod("setSkinName", String.class).invoke(trait, skinName);
    }

    static void destroy(int id) {
        try {
            Object npc = byId(id);
            if (npc != null) npc.getClass().getMethod("destroy").invoke(npc);
        } catch (ReflectiveOperationException ignored) {}
    }

    record Created(int id, Entity entity) {}
}
