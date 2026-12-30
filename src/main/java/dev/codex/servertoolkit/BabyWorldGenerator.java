package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

public final class BabyWorldGenerator {
    private final JavaPlugin plugin;
    private World lobby;
    private World arena;

    public BabyWorldGenerator(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void generateIfNeeded() {
        String lobbyName = plugin.getConfig().getString("baby.lobby-world", "baby_lobby");
        String arenaName = plugin.getConfig().getString("baby.arena-world", "baby_arena");
        if (lobbyName == null || lobbyName.isBlank()) lobbyName = "baby_lobby";
        if (arenaName == null || arenaName.isBlank()) arenaName = "baby_arena";
        lobby = Bukkit.getWorld(lobbyName);
        if (lobby == null) lobby = new WorldCreator(lobbyName).environment(World.Environment.THE_END).createWorld();
        arena = Bukkit.getWorld(arenaName);
        if (arena == null) arena = new WorldCreator(arenaName).environment(World.Environment.NORMAL).createWorld();
        if (lobby == null || arena == null) throw new IllegalStateException("BABY-Welten konnten nicht erstellt werden.");
        lobby.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        lobby.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        lobby.setTime(18000L);
        arena.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        arena.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        arena.setTime(6000L);
        if (!plugin.getConfig().getBoolean("baby.map-generated", false)) {
            buildEndLobby();
            buildOverworldMap();
            plugin.getConfig().set("baby.map-generated", true);
            plugin.saveConfig();
            plugin.getLogger().info("BABY-Map wurde in baby_lobby (End) und baby_arena (Overworld) generiert.");
        }
    }

    public World lobbyWorld() { return lobby; }
    public World arenaWorld() { return arena; }
    public Location lobbySpawn() { return new Location(lobby, 0.5, 82, 0.5, 0, 0); }
    public Location arenaSpawn() { return new Location(arena, 0.5, 81, 0.5, 0, 0); }

    private void buildEndLobby() {
        int y = 78;
        fill(lobby, -18, y - 3, -18, 18, y - 1, 18, Material.END_STONE);
        fill(lobby, -16, y, -16, 16, y, 16, Material.PURPUR_BLOCK);
        fill(lobby, -5, y, -5, 5, y, 5, Material.PURPUR_PILLAR);
        fill(lobby, -4, y + 1, -4, 4, y + 1, 4, Material.PURPUR_BLOCK);
        fill(lobby, -2, y + 2, -2, 2, y + 2, 2, Material.END_ROD);
        for (int x : new int[]{-13, 13}) for (int z : new int[]{-13, 13}) {
            fill(lobby, x - 1, y + 1, z - 1, x + 1, y + 5, z + 1, Material.PURPUR_PILLAR);
            lobby.getBlockAt(x, y + 6, z).setType(Material.END_ROD, false);
        }
        lobby.setSpawnLocation(lobbySpawn());
        lobby.getBlockAt(0, y + 1, 0).setType(Material.BEACON, false);
    }

    private void buildOverworldMap() {
        int y = 78;
        fill(arena, -64, y - 5, -64, 64, y - 1, 64, Material.STONE);
        fill(arena, -64, y, -64, 64, y, 64, Material.GRASS_BLOCK);
        fill(arena, -64, y + 1, -64, 64, y + 32, 64, Material.AIR);
        // Main roads and village square.
        fill(arena, -5, y + 1, -64, 5, y + 1, 64, Material.COBBLESTONE);
        fill(arena, -64, y + 1, -5, 64, y + 1, 5, Material.COBBLESTONE);
        fill(arena, -10, y + 1, -10, 10, y + 1, 10, Material.STONE_BRICKS);
        // Four themed homes around the square.
        house(-38, -38, 15, 13, Material.OAK_PLANKS, Material.BRICKS);
        house(23, -38, 15, 13, Material.SPRUCE_PLANKS, Material.DARK_OAK_PLANKS);
        house(-38, 23, 15, 13, Material.BIRCH_PLANKS, Material.BIRCH_PLANKS);
        house(23, 23, 15, 13, Material.OAK_PLANKS, Material.RED_NETHER_BRICKS);
        // Laundry building with water basins and machine-looking dispensers.
        house(-10, -31, 20, 13, Material.QUARTZ_BLOCK, Material.LIGHT_BLUE_CONCRETE);
        fill(arena, -6, y + 1, -27, -2, y + 1, -23, Material.WATER);
        for (int x : new int[]{-8, -3}) {
            arena.getBlockAt(x, y + 1, -32).setType(Material.DISPENSER, false);
            arena.getBlockAt(x, y + 2, -32).setType(Material.IRON_BLOCK, false);
            arena.getBlockAt(x, y + 3, -32).setType(Material.LIGHT_BLUE_STAINED_GLASS, false);
        }
        // Small park/playground and a fenced boundary.
        fill(arena, 18, y + 1, -10, 43, y + 1, 10, Material.MOSS_BLOCK);
        for (int x = 20; x <= 41; x += 3) {
            arena.getBlockAt(x, y + 2, 0).setType(Material.OAK_FENCE, false);
            arena.getBlockAt(x, y + 3, 0).setType(Material.LANTERN, false);
        }
        for (int x = -63; x <= 63; x++) {
            arena.getBlockAt(x, y + 1, -63).setType(Material.OAK_FENCE, false);
            arena.getBlockAt(x, y + 1, 63).setType(Material.OAK_FENCE, false);
        }
        for (int z = -62; z <= 62; z++) {
            arena.getBlockAt(-63, y + 1, z).setType(Material.OAK_FENCE, false);
            arena.getBlockAt(63, y + 1, z).setType(Material.OAK_FENCE, false);
        }
        arena.setSpawnLocation(arenaSpawn());
        arena.getBlockAt(0, y + 1, 0).setType(Material.SEA_LANTERN, false);
    }

    private void house(int x, int z, int width, int depth, Material wall, Material roof) {
        int y = 79;
        fill(arena, x, y, z, x + width - 1, y + 5, z + depth - 1, Material.AIR);
        fill(arena, x, y, z, x + width - 1, y, z + depth - 1, Material.SMOOTH_STONE);
        for (int yy = y + 1; yy <= y + 4; yy++) {
            for (int xx = x; xx < x + width; xx++) {
                arena.getBlockAt(xx, yy, z).setType(wall, false);
                arena.getBlockAt(xx, yy, z + depth - 1).setType(wall, false);
            }
            for (int zz = z; zz < z + depth; zz++) {
                arena.getBlockAt(x, yy, zz).setType(wall, false);
                arena.getBlockAt(x + width - 1, yy, zz).setType(wall, false);
            }
        }
        // Front door and windows.
        arena.getBlockAt(x + width / 2, y + 1, z).setType(Material.AIR, false);
        arena.getBlockAt(x + width / 2, y + 2, z).setType(Material.AIR, false);
        arena.getBlockAt(x + 2, y + 3, z).setType(Material.GLASS_PANE, false);
        arena.getBlockAt(x + width - 3, y + 3, z).setType(Material.GLASS_PANE, false);
        fill(arena, x - 1, y + 5, z - 1, x + width, y + 5, z + depth, roof);
        fill(arena, x - 2, y + 6, z - 2, x + width + 1, y + 6, z + depth + 1, roof);
    }

    private void fill(World world, int x1, int y1, int z1, int x2, int y2, int z2, Material material) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                    world.getBlockAt(x, y, z).setType(material, false);
    }
}
