package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

public final class BabyWorldGenerator {
    private final JavaPlugin plugin;
    private World lobby;
    private World arena;

    public BabyWorldGenerator(JavaPlugin plugin) { this.plugin = plugin; }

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
        if (plugin.getConfig().getInt("baby.map-version", 0) < 3) {
            buildEndLobby();
            buildLuxuryVilla();
            placeBabyFurniture();
            plugin.getConfig().set("baby.map-generated", true);
            plugin.getConfig().set("baby.map-version", 3);
            plugin.saveConfig();
            plugin.getLogger().info("BABY-Luxusvilla mit Pool und sechs texturierten Baby-Blöcken wurde generiert.");
        }
    }

    public World lobbyWorld() { return lobby; }
    public World arenaWorld() { return arena; }
    public Location lobbySpawn() { return new Location(lobby, 0.5, 82, 0.5, 0, 0); }
    public Location arenaSpawn() { return new Location(arena, 0.5, 81, 0.5, 180, 0); }

    private void buildEndLobby() {
        int y = 78;
        fill(lobby, -22, y - 4, -22, 22, y - 1, 22, Material.END_STONE);
        fill(lobby, -20, y, -20, 20, y, 20, Material.PURPUR_BLOCK);
        fill(lobby, -7, y, -7, 7, y, 7, Material.POLISHED_BLACKSTONE_BRICKS);
        fill(lobby, -5, y + 1, -5, 5, y + 1, 5, Material.PURPUR_BLOCK);
        fill(lobby, -2, y + 2, -2, 2, y + 2, 2, Material.SEA_LANTERN);
        for (int x : new int[]{-16, 16}) for (int z : new int[]{-16, 16}) {
            fill(lobby, x - 1, y + 1, z - 1, x + 1, y + 7, z + 1, Material.PURPUR_PILLAR);
            lobby.getBlockAt(x, y + 8, z).setType(Material.END_ROD, false);
        }
        fill(lobby, -12, y + 1, -1, -9, y + 4, 1, Material.PURPUR_PILLAR);
        fill(lobby, 9, y + 1, -1, 12, y + 4, 1, Material.PURPUR_PILLAR);
        lobby.getBlockAt(0, y + 1, 0).setType(Material.BEACON, false);
        lobby.setSpawnLocation(lobbySpawn());
    }

    private void buildLuxuryVilla() {
        int y = 78;
        // Clear the previous generated BABY map footprint before replacing it.
        fill(arena, -72, y - 5, -72, 72, y + 40, 72, Material.AIR);
        fill(arena, -72, y - 5, -72, 72, y - 1, 72, Material.STONE);
        fill(arena, -72, y, -72, 72, y, 72, Material.GRASS_BLOCK);
        fill(arena, -72, y + 1, -72, 72, y + 38, 72, Material.AIR);

        // Gated property, driveway and landscaped garden.
        fill(arena, -2, y + 1, 30, 2, y + 1, 70, Material.SMOOTH_QUARTZ);
        fill(arena, -25, y + 1, 24, 25, y + 1, 30, Material.POLISHED_ANDESITE);
        for (int x = -68; x <= 68; x++) {
            arena.getBlockAt(x, y + 1, -68).setType(Material.SMOOTH_QUARTZ, false);
            arena.getBlockAt(x, y + 1, 68).setType(Material.SMOOTH_QUARTZ, false);
        }
        for (int z = -67; z <= 67; z++) {
            arena.getBlockAt(-68, y + 1, z).setType(Material.SMOOTH_QUARTZ, false);
            arena.getBlockAt(68, y + 1, z).setType(Material.SMOOTH_QUARTZ, false);
        }
        for (int x : new int[]{-55, -42, 42, 55}) {
            fill(arena, x - 2, y + 1, -58, x + 2, y + 4, -54, Material.OAK_LEAVES);
            arena.getBlockAt(x, y + 5, -56).setType(Material.SEA_LANTERN, false);
        }
        // Main two-storey modern villa.
        buildVillaShell(-25, -24, 50, 42, y + 1);
        // Wide glass facade and balcony.
        fill(arena, -18, y + 3, -24, 18, y + 8, -24, Material.BLACK_STAINED_GLASS);
        fill(arena, -20, y + 9, -23, 20, y + 9, -13, Material.SMOOTH_QUARTZ);
        fill(arena, -20, y + 10, -23, 20, y + 10, -13, Material.QUARTZ_SLAB);
        for (int x = -19; x <= 19; x += 2) arena.getBlockAt(x, y + 10, -23).setType(Material.IRON_BARS, false);
        // Roof terrace and parapet.
        fill(arena, -28, y + 12, -27, 28, y + 12, 21, Material.SMOOTH_QUARTZ);
        fill(arena, -28, y + 13, -27, 28, y + 13, -27, Material.SMOOTH_QUARTZ);
        fill(arena, -28, y + 13, 21, 28, y + 13, 21, Material.SMOOTH_QUARTZ);
        // Entrance, foyer, living room and kitchen furniture.
        fill(arena, -4, y + 1, -25, 4, y + 1, -22, Material.SMOOTH_QUARTZ);
        fill(arena, -7, y + 1, -17, 7, y + 1, -7, Material.SPRUCE_PLANKS);
        fill(arena, -5, y + 2, -15, 5, y + 2, -13, Material.RED_CARPET);
        fill(arena, -20, y + 2, -4, -12, y + 2, 12, Material.POLISHED_DIORITE);
        fill(arena, -19, y + 2, -3, -13, y + 2, 3, Material.GRAY_CARPET);
        fill(arena, 12, y + 2, -4, 21, y + 2, 14, Material.SMOOTH_QUARTZ);
        fill(arena, 13, y + 2, -3, 20, y + 2, 0, Material.BIRCH_PLANKS);
        for (int x = -18; x <= -14; x += 2) arena.getBlockAt(x, y + 3, 8).setType(Material.FLOWER_POT, false);
        // Staircase and upper-floor bedrooms.
        for (int i = 0; i < 10; i++) {
            fill(arena, -3 + i, y + 2 + i, 8, 3 + i, y + 2 + i, 10, Material.QUARTZ_STAIRS);
        }
        fill(arena, -22, y + 7, -20, 22, y + 7, 16, Material.SMOOTH_QUARTZ);
        fill(arena, -20, y + 8, -18, -5, y + 8, -5, Material.PINK_CARPET);
        fill(arena, 5, y + 8, -18, 20, y + 8, -5, Material.LIGHT_BLUE_CARPET);
        fill(arena, -20, y + 8, 2, -5, y + 8, 15, Material.PURPLE_CARPET);
        fill(arena, 5, y + 8, 2, 20, y + 8, 15, Material.GREEN_CARPET);
        // Pool with deck, water, lights and loungers.
        fill(arena, -48, y + 1, -15, -29, y + 1, 17, Material.SPRUCE_PLANKS);
        fill(arena, -46, y + 1, -13, -31, y + 1, 15, Material.LIGHT_BLUE_CONCRETE);
        fill(arena, -45, y + 2, -12, -32, y + 2, 14, Material.WATER);
        for (int x : new int[]{-44, -33}) for (int z : new int[]{-11, 13})
            arena.getBlockAt(x, y + 1, z).setType(Material.SEA_LANTERN, false);
        for (int z : new int[]{-9, -3, 3, 9}) {
            fill(arena, -54, y + 1, z, -50, y + 1, z + 1, Material.WHITE_CONCRETE);
            fill(arena, -54, y + 2, z, -50, y + 2, z, Material.WHITE_CARPET);
        }
        // Hot tub and outdoor shower.
        fill(arena, -57, y + 1, 23, -47, y + 1, 33, Material.SMOOTH_QUARTZ);
        fill(arena, -55, y + 2, 25, -49, y + 2, 31, Material.WATER);
        fill(arena, -60, y + 1, 25, -60, y + 5, 31, Material.IRON_BLOCK);
        arena.getBlockAt(-59, y + 5, 28).setType(Material.WATER, false);
        // Garage, laundry room and baby-interactive stations.
        fill(arena, 30, y + 1, -22, 54, y + 1, 4, Material.POLISHED_ANDESITE);
        fill(arena, 30, y + 2, -22, 54, y + 8, 4, Material.AIR);
        fill(arena, 30, y + 2, -22, 54, y + 2, 4, Material.SMOOTH_STONE);
        fill(arena, 30, y + 3, -22, 30, y + 7, 4, Material.IRON_BLOCK);
        fill(arena, 54, y + 3, -22, 54, y + 7, 4, Material.IRON_BLOCK);
        for (int x : new int[]{35, 44}) {
            arena.getBlockAt(x, y + 3, -20).setType(Material.DISPENSER, false);
            arena.getBlockAt(x, y + 4, -20).setType(Material.IRON_BLOCK, false);
            arena.getBlockAt(x, y + 5, -20).setType(Material.LIGHT_BLUE_STAINED_GLASS, false);
        }
        // Garden paths, flower beds, trees and play zone.
        fill(arena, -68, y + 1, 38, 68, y + 1, 42, Material.MUD_BRICKS);
        fill(arena, 28, y + 1, 25, 58, y + 1, 55, Material.MOSS_BLOCK);
        for (int[] pos : new int[][]{{35,32},{50,32},{35,48},{50,48},{-40,45},{-55,42}}) {
            fill(arena, pos[0]-1, y+1, pos[1]-1, pos[0]+1, y+5, pos[1]+1, Material.OAK_LOG);
            fill(arena, pos[0]-3, y+5, pos[1]-3, pos[0]+3, y+8, pos[1]+3, Material.OAK_LEAVES);
        }
        fill(arena, 32, y + 1, 44, 54, y + 1, 46, Material.YELLOW_CONCRETE);
        fill(arena, 41, y + 1, 38, 45, y + 1, 52, Material.RED_CONCRETE);
        for (int x = -65; x <= 65; x += 5) arena.getBlockAt(x, y + 2, 67).setType(Material.LANTERN, false);
        arena.setSpawnLocation(arenaSpawn());
    }


    /** Platziert die sechs Baby-Möbel als 3D-Blockmodelle in der generierten BABY-Arena. */
    private void placeBabyFurniture() {
        NamespacedKey marker = new NamespacedKey(plugin, "baby_worldgen_furniture");
        arena.getEntities().stream()
                .filter(entity -> entity.getPersistentDataContainer().has(marker, PersistentDataType.BYTE))
                .forEach(org.bukkit.entity.Entity::remove);
        placeBabyBlock(marker, Material.DISPENSER, 10001, 35, 81, -20);
        placeBabyBlock(marker, Material.IRON_BLOCK, 10002, 44, 81, -20);
        placeBabyBlock(marker, Material.WHITE_BED, 10003, 12, 87, -12);
        placeBabyBlock(marker, Material.CAULDRON, 10004, -62, 79, 28);
        placeBabyBlock(marker, Material.JUKEBOX, 10005, 38, 80, 44);
        placeBabyBlock(marker, Material.SLIME_BLOCK, 10006, 49, 80, 44);
    }

    private void placeBabyBlock(NamespacedKey marker, Material base, int modelData, int x, int y, int z) {
        arena.getBlockAt(x, y, z).setType(Material.BARRIER, false);
        ItemStack stack = new ItemStack(base);
        ItemMeta meta = stack.getItemMeta();
        meta.setCustomModelData(modelData);
        stack.setItemMeta(meta);
        Location center = new Location(arena, x + 0.5, y + 0.5, z + 0.5);
        ItemDisplay display = arena.spawn(center, ItemDisplay.class);
        display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
        display.setItemStack(stack);
        display.setInvulnerable(true);
        display.setPersistent(true);
        display.getPersistentDataContainer().set(marker, PersistentDataType.BYTE, (byte) 1);

        // Unsichtbare Klickfläche: die Baby-Geräte lassen sich auch direkt in der Arena benutzen.
        NamespacedKey machineKey = new NamespacedKey(plugin, "baby_washing_machine");
        NamespacedKey displayKey = new NamespacedKey(plugin, "baby_machine_display");
        Location hitboxLocation = new Location(arena, x + 0.5, y, z + 0.5);
        Interaction hitbox = arena.spawn(hitboxLocation, Interaction.class);
        hitbox.setInteractionWidth(0.95f);
        hitbox.setInteractionHeight(1.0f);
        hitbox.setResponsive(true);
        hitbox.setPersistent(true);
        hitbox.getPersistentDataContainer().set(marker, PersistentDataType.BYTE, (byte) 1);
        hitbox.getPersistentDataContainer().set(machineKey, PersistentDataType.BYTE, (byte) 1);
        hitbox.getPersistentDataContainer().set(displayKey, PersistentDataType.STRING, display.getUniqueId().toString());
    }

    private void buildVillaShell(int x, int z, int width, int depth, int floorY) {
        fill(arena, x, floorY, z, x + width, floorY, z + depth, Material.SMOOTH_QUARTZ);
        for (int yy = floorY + 1; yy <= floorY + 11; yy++) {
            for (int xx = x; xx <= x + width; xx++) {
                arena.getBlockAt(xx, yy, z).setType(Material.QUARTZ_BLOCK, false);
                arena.getBlockAt(xx, yy, z + depth).setType(Material.QUARTZ_BLOCK, false);
            }
            for (int zz = z; zz <= z + depth; zz++) {
                arena.getBlockAt(x, yy, zz).setType(Material.QUARTZ_BLOCK, false);
                arena.getBlockAt(x + width, yy, zz).setType(Material.QUARTZ_BLOCK, false);
            }
        }
        fill(arena, x + 1, floorY + 1, z + 1, x + width - 1, floorY + 10, z + depth - 1, Material.AIR);
        fill(arena, x - 2, floorY + 12, z - 2, x + width + 2, floorY + 12, z + depth + 2, Material.SMOOTH_QUARTZ);
        // Large windows around the building.
        for (int xx = x + 4; xx < x + width - 3; xx += 4) {
            fill(arena, xx, floorY + 3, z, xx + 1, floorY + 6, z, Material.BLACK_STAINED_GLASS);
            fill(arena, xx, floorY + 3, z + depth, xx + 1, floorY + 6, z + depth, Material.BLACK_STAINED_GLASS);
        }
        for (int zz = z + 4; zz < z + depth - 3; zz += 4) {
            fill(arena, x, floorY + 3, zz, x, floorY + 6, zz + 1, Material.BLACK_STAINED_GLASS);
            fill(arena, x + width, floorY + 3, zz, x + width, floorY + 6, zz + 1, Material.BLACK_STAINED_GLASS);
        }
    }

    private void fill(World world, int x1, int y1, int z1, int x2, int y2, int z2, Material material) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                    world.getBlockAt(x, y, z).setType(material, false);
    }
}
