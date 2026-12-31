package dev.codex.servertoolkit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;

public final class ModeNpcManager implements Listener {
    private final JavaPlugin plugin;
    private final NamespacedKey npcKey;
    private final NamespacedKey editorKey;
    private final Map<UUID, PendingInput> pendingInputs = new HashMap<>();
    private record PendingInput(String npcId, String field) {}
    private final File file;
    private final YamlConfiguration data;

    public ModeNpcManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.npcKey = new NamespacedKey(plugin, "mode_npc_id");
        this.editorKey = new NamespacedKey(plugin, "mode_npc_editor_action");
        this.file = new File(plugin.getDataFolder(), "mode-npcs.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        loadNpcs();
    }

    private void loadNpcs() {
        ConfigurationSection section = data.getConfigurationSection("npcs");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            String worldName = data.getString("npcs." + id + ".world", "");
            World world = Bukkit.getWorld(worldName);
            if (world == null) continue;
            try {
                Location location = new Location(world,
                        data.getDouble("npcs." + id + ".x"),
                        data.getDouble("npcs." + id + ".y"),
                        data.getDouble("npcs." + id + ".z"));
                if ("PLAYER".equalsIgnoreCase(data.getString("npcs." + id + ".type", ""))) {
                    int citizensId = data.getInt("npcs." + id + ".citizens-id", -1);
                    if (citizensId < 0 || !CitizensNpcBridge.available()) continue;
                    Object citizensNpc = CitizensNpcBridge.byId(citizensId);
                    if (citizensNpc == null) continue;
                    CitizensNpcBridge.spawn(citizensNpc, location);
                    Entity entity = CitizensNpcBridge.entity(citizensNpc);
                    if (entity != null) configurePlayerEntity(entity, id);
                    CitizensNpcBridge.setName(citizensNpc, color(data.getString("npcs." + id + ".name", "NPC")));
                    CitizensNpcBridge.setSkin(citizensNpc, data.getString("npcs." + id + ".skin-name", ""));
                } else {
                    UUID entityId = UUID.fromString(data.getString("npcs." + id + ".entity", ""));
                    Entity entity = Bukkit.getEntity(entityId);
                    if (entity instanceof Villager villager) configure(villager, id);
                    else {
                        Villager villager = (Villager) world.spawnEntity(location, EntityType.VILLAGER);
                        configure(villager, id);
                    }
                }
            } catch (ReflectiveOperationException | IllegalArgumentException ignored) { }
        }
    }

    public void handleCommand(Player player, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            player.sendMessage(color("&6/modenpc create player <Minecraft-Name> &7- Spieler-NPC mit diesem Skin erstellen"));
            player.sendMessage(color("&6/modenpc create <modus> &7- Modus-NPC erstellen"));
            player.sendMessage(color("&6/modenpc edit <id> &7- NPC-Menü und Rangrecht bearbeiten"));
            player.sendMessage(color("&6/modenpc setname <id> <Name> &7- Name ändern"));
            player.sendMessage(color("&6/modenpc setpermission <id> <Permission> &7- Editier-Rang setzen"));
            player.sendMessage(color("&6/modenpc addaction <id> <Titel> <Befehl> <Permission|-> &7- Menüpunkt hinzufügen"));
            player.sendMessage(color("&6/modenpc clearactions <id> &7- Menü leeren"));
            player.sendMessage(color("&6/modenpc remove <id> &7- NPC entfernen"));
            player.sendMessage(color("&6/modenpc list &7- NPC-IDs anzeigen"));
            return;
        }
        if (!player.hasPermission("servertoolkit.npc.manage")) {
            player.sendMessage(color("&cDafür brauchst du die Berechtigung servertoolkit.npc.manage."));
            return;
        }
        if (args[0].equalsIgnoreCase("create") && args.length >= 3 && args[1].equalsIgnoreCase("player")) {
            createPlayerNpc(player, args[2]);
            return;
        }
        if (args[0].equalsIgnoreCase("create") && args.length >= 2) {
            String mode = args[1].toUpperCase(Locale.ROOT);
            if (!List.of("SURVIVAL", "LOBBY", "LIFESTEAL", "BABY", "EVENT").contains(mode)) {
                player.sendMessage(color("&cModus: SURVIVAL, LOBBY, LIFESTEAL, BABY oder EVENT."));
                return;
            }
            Villager villager = (Villager) player.getWorld().spawnEntity(player.getLocation(), EntityType.VILLAGER);
            String id = UUID.randomUUID().toString().substring(0, 8);
            data.set("npcs." + id + ".mode", mode);
            data.set("npcs." + id + ".world", player.getWorld().getName());
            data.set("npcs." + id + ".x", player.getLocation().getX());
            data.set("npcs." + id + ".y", player.getLocation().getY());
            data.set("npcs." + id + ".z", player.getLocation().getZ());
            data.set("npcs." + id + ".name", defaultName(mode));
            data.set("npcs." + id + ".edit-permission", "servertoolkit.npc.manage");
            data.set("npcs." + id + ".actions", defaultActions(mode));
            configure(villager, id);
            save();
            player.sendMessage(color("&aNPC erstellt: &e" + id + " &7(" + mode + ")"));
            return;
        }
        if (args[0].equalsIgnoreCase("list")) {
            ConfigurationSection section = data.getConfigurationSection("npcs");
            if (section == null || section.getKeys(false).isEmpty()) player.sendMessage(color("&7Keine Mode-NPCs vorhanden."));
            else for (String id : section.getKeys(false))
                player.sendMessage(color("&e" + id + " &7- " + data.getString("npcs." + id + ".mode")));
            return;
        }
        if (args[0].equalsIgnoreCase("remove") && args.length >= 2) {
            String id = args[1];
            ConfigurationSection npc = data.getConfigurationSection("npcs." + id);
            if (npc == null) { player.sendMessage(color("&cNPC nicht gefunden.")); return; }
            UUID uuid = UUID.fromString(npc.getString("entity", ""));
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) entity.remove();
            data.set("npcs." + id, null);
            save();
            player.sendMessage(color("&aNPC entfernt."));
            return;
        }
        if (args[0].equalsIgnoreCase("edit") && args.length >= 2) {
            openEditor(player, args[1]);
            return;
        }
        if (args[0].equalsIgnoreCase("setname") && args.length >= 3) {
            ConfigurationSection npc = data.getConfigurationSection("npcs." + args[1]);
            if (npc == null) { player.sendMessage(color("&cNPC nicht gefunden.")); return; }
            String permission = npc.getString("edit-permission", "servertoolkit.npc.manage");
            if (!player.hasPermission(permission)) { player.sendMessage(color("&cDir fehlt: " + permission)); return; }
            String name = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
            npc.set("name", name);
            refreshNpc(args[1]); save();
            player.sendMessage(color("&aNPC-Name aktualisiert."));
            return;
        }
        if (args[0].equalsIgnoreCase("setpermission") && args.length == 3) {
            ConfigurationSection npc = data.getConfigurationSection("npcs." + args[1]);
            if (npc == null) { player.sendMessage(color("&cNPC nicht gefunden.")); return; }
            if (!player.hasPermission("servertoolkit.npc.manage")) { player.sendMessage(color("&cKeine Rechte.")); return; }
            npc.set("edit-permission", args[2]); save();
            player.sendMessage(color("&aEditier-Rangrecht gesetzt: " + args[2]));
            return;
        }
        if (args[0].equalsIgnoreCase("addaction") && args.length >= 5) {
            ConfigurationSection npc = data.getConfigurationSection("npcs." + args[1]);
            if (npc == null) { player.sendMessage(color("&cNPC nicht gefunden.")); return; }
            String permission = npc.getString("edit-permission", "servertoolkit.npc.manage");
            if (!player.hasPermission(permission)) { player.sendMessage(color("&cDir fehlt: " + permission)); return; }
            List<String> actions = npc.getStringList("actions");
            actions.add(args[2] + "|" + args[3] + "|" + (args[4].equals("-") ? "" : args[4]));
            npc.set("actions", actions); save();
            player.sendMessage(color("&aMenü-Aktion hinzugefügt."));
            return;
        }
        if (args[0].equalsIgnoreCase("clearactions") && args.length == 2) {
            ConfigurationSection npc = data.getConfigurationSection("npcs." + args[1]);
            if (npc == null) { player.sendMessage(color("&cNPC nicht gefunden.")); return; }
            String permission = npc.getString("edit-permission", "servertoolkit.npc.manage");
            if (!player.hasPermission(permission)) { player.sendMessage(color("&cDir fehlt: " + permission)); return; }
            npc.set("actions", new ArrayList<String>()); save();
            player.sendMessage(color("&aMenü geleert."));
            return;
        }
        player.sendMessage(color("&cUngültiger Befehl. /modenpc help"));
    }

    private void openEditor(Player player, String id) {
        ConfigurationSection npc = data.getConfigurationSection("npcs." + id);
        if (npc == null) { player.sendMessage(color("&cNPC nicht gefunden.")); return; }
        String permission = npc.getString("edit-permission", "servertoolkit.npc.manage");
        if (!player.hasPermission(permission)) { player.sendMessage(color("&cDir fehlt: " + permission)); return; }
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "NPC-Editor:" + id);
        inv.setItem(10, editorItem(Material.NAME_TAG, "&eName bearbeiten", "name:" + id, "&7Aktuell: " + npc.getString("name", "Modus"), "&eKlicken und im Chat eingeben"));
        inv.setItem(12, editorItem(Material.PLAYER_HEAD, "&bSpieler-Skin", "skin:" + id, "&7Typ: " + npc.getString("type", "VILLAGER"), "&7Skin: " + npc.getString("skin-name", "—"), "&eKlicken zum Ändern"));
        inv.setItem(14, editorItem(Material.COMMAND_BLOCK, "&aAktionen bearbeiten", "actions:" + id, "&7Aktionen: " + npc.getStringList("actions").size(), "&eKlicken zum Öffnen"));
        inv.setItem(16, editorItem(Material.TRIPWIRE_HOOK, "&cEditier-Berechtigung", "permission:" + id, "&7Aktuell: " + permission, "&eKlicken und im Chat eingeben"));
        inv.setItem(22, editorItem(Material.BARRIER, "&4NPC löschen", "delete:" + id, "&7Entfernt diesen NPC"));
        player.openInventory(inv);
    }

    private ItemStack editorItem(Material material, String name, String action, String... lore) {
        ItemStack stack = item(material, name, lore);
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(editorKey, PersistentDataType.STRING, action);
        stack.setItemMeta(meta);
        return stack;
    }

    private void prompt(Player player, String id, String field, String message) {
        pendingInputs.put(player.getUniqueId(), new PendingInput(id, field));
        player.closeInventory();
        player.sendMessage(color(message));
        player.sendMessage(color("&7Schreibe &cabbrechen &7zum Abbrechen."));
    }

    private void openActionsEditor(Player player, String id) {
        ConfigurationSection npc = data.getConfigurationSection("npcs." + id);
        if (npc == null) return;
        Inventory inv = Bukkit.createInventory(null, 54, ChatColor.DARK_AQUA + "NPC-Aktionen:" + id);
        List<String> actions = npc.getStringList("actions");
        for (int i = 0; i < Math.min(45, actions.size()); i++) {
            String[] parts = actions.get(i).split("\\|", 3);
            inv.setItem(i, editorItem(Material.PAPER, "&e" + (parts.length > 0 ? parts[0] : "Aktion"), "removeaction:" + id + ":" + i,
                    "&7Befehl: " + (parts.length > 1 ? parts[1] : ""), "&7Recht: " + (parts.length > 2 && !parts[2].isBlank() ? parts[2] : "Alle"), "&cKlicken zum Löschen"));
        }
        inv.setItem(49, editorItem(Material.EMERALD, "&aAktion hinzufügen", "addaction:" + id, "&7Titel|Befehl|Permission"));
        inv.setItem(45, editorItem(Material.ARROW, "&eZurück", "back:" + id));
        player.openInventory(inv);
    }

    private void cycleAppearance(String id) {
        ConfigurationSection npc = data.getConfigurationSection("npcs." + id);
        if (npc == null) return;
        Villager.Type[] types = Villager.Type.values();
        Villager.Profession[] professions = Villager.Profession.values();
        String currentType = npc.getString("villager-type", "PLAINS");
        String currentProfession = npc.getString("profession", "NONE");
        int ti = 0, pi = 0;
        for (int i = 0; i < types.length; i++) if (types[i].name().equals(currentType)) ti = (i + 1) % types.length;
        for (int i = 0; i < professions.length; i++) if (professions[i].name().equals(currentProfession)) pi = (i + 1) % professions.length;
        npc.set("villager-type", types[ti].name());
        npc.set("profession", professions[pi].name());
        refreshNpc(id);
        save();
    }

    @EventHandler public void onNpcClick(PlayerInteractEntityEvent event) {
        Entity clicked = event.getRightClicked();
        String id = clicked.getPersistentDataContainer().get(npcKey, PersistentDataType.STRING);
        if (id == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        ConfigurationSection npc = data.getConfigurationSection("npcs." + id);
        if (npc == null) return;
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + npc.getString("name", "Modus"));
        List<String> actions = npc.getStringList("actions");
        for (int i = 0; i < Math.min(7, actions.size()); i++) {
            String[] parts = actions.get(i).split("\\|", 3);
            String label = parts.length > 0 ? parts[0] : "Spielen";
            String command = parts.length > 1 ? parts[1] : "";
            String permission = parts.length > 2 ? parts[2] : "";
            ItemStack stack = item(Material.NETHER_STAR, "&a" + label, "&7Klicken zum Ausführen", permission.isBlank() ? "&aFür alle Spieler" : "&eRangrecht: " + permission);
            ItemMeta meta = stack.getItemMeta();
            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "mode_npc_action"), PersistentDataType.STRING, command);
            stack.setItemMeta(meta);
            inv.setItem(10 + i, stack);
        }
        player.openInventory(inv);
    }

    @EventHandler public void onMenuClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String title = event.getView().getTitle();
        boolean editor = title.startsWith(ChatColor.DARK_AQUA + "NPC-Editor:")
                || title.startsWith(ChatColor.DARK_AQUA + "NPC-Aktionen:");
        if (editor) {
            event.setCancelled(true);
            ItemStack stack = event.getCurrentItem();
            if (stack == null || !stack.hasItemMeta()) return;
            String action = stack.getItemMeta().getPersistentDataContainer().get(editorKey, PersistentDataType.STRING);
            if (action == null) return;
            String[] bits = action.split(":", 3);
            String op = bits[0];
            String id = bits.length > 1 ? bits[1] : "";
            if (op.equals("back")) { openEditor(player, id); return; }
            ConfigurationSection npc = data.getConfigurationSection("npcs." + id);
            if (npc == null) { player.closeInventory(); return; }
            String required = npc.getString("edit-permission", "servertoolkit.npc.manage");
            if (!player.hasPermission(required)) { player.sendMessage(color("&cDir fehlt: " + required)); return; }
            switch (op) {
                case "name" -> prompt(player, id, "name", "&eGib den neuen NPC-Namen ein:");
                case "permission" -> prompt(player, id, "permission", "&eGib die Editor-Permission ein:");
                case "skin" -> {
                    if ("PLAYER".equalsIgnoreCase(npc.getString("type", "VILLAGER")))
                        prompt(player, id, "skin", "&eMinecraft-Spielernamen für den Skin eingeben:");
                    else { cycleAppearance(id); openEditor(player, id); }
                }
                case "actions" -> openActionsEditor(player, id);
                case "addaction" -> prompt(player, id, "action", "&eAktion eingeben: Titel|Befehl|Permission (Permission optional, - für alle):");
                case "removeaction" -> {
                    if (bits.length == 3) try {
                        int index = Integer.parseInt(bits[2]);
                        List<String> actions = npc.getStringList("actions");
                        if (index >= 0 && index < actions.size()) actions.remove(index);
                        npc.set("actions", actions); save(); openActionsEditor(player, id);
                    } catch (NumberFormatException ignored) { }
                }
                case "delete" -> {
                    if ("PLAYER".equalsIgnoreCase(npc.getString("type", ""))) {
                        CitizensNpcBridge.destroy(npc.getInt("citizens-id", -1));
                    } else {
                        try {
                            Entity entity = Bukkit.getEntity(UUID.fromString(npc.getString("entity", "")));
                            if (entity != null) entity.remove();
                        } catch (IllegalArgumentException ignored) { }
                    }
                    data.set("npcs." + id, null); save(); player.closeInventory();
                    player.sendMessage(color("&aNPC gelöscht."));
                }
            }
            return;
        }
        if (!title.startsWith(ChatColor.DARK_AQUA.toString())) return;
        ItemStack stack = event.getCurrentItem();
        if (stack == null || !stack.hasItemMeta()) return;
        String command = stack.getItemMeta().getPersistentDataContainer().get(new NamespacedKey(plugin, "mode_npc_action"), PersistentDataType.STRING);
        if (command == null) return;
        event.setCancelled(true);
        String permission = stack.getItemMeta().getLore() == null ? "" : stack.getItemMeta().getLore().stream().filter(x -> ChatColor.stripColor(x).startsWith("Rangrecht:")).findFirst().orElse("");
        if (!permission.isBlank()) {
            String node = ChatColor.stripColor(permission).substring("Rangrecht:".length()).trim();
            if (!player.hasPermission(node)) { player.sendMessage(color("&cDafür fehlt dir der Rang: " + node)); return; }
        }
        player.closeInventory();
        if (!command.isBlank()) player.performCommand(command.startsWith("/") ? command.substring(1) : command);
    }

    @EventHandler public void onNpcEditorChat(AsyncPlayerChatEvent event) {
        PendingInput pending = pendingInputs.remove(event.getPlayer().getUniqueId());
        if (pending == null) return;
        event.setCancelled(true);
        String input = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = Bukkit.getPlayer(event.getPlayer().getUniqueId());
            if (player == null || !player.isOnline()) return;
            if (input.equalsIgnoreCase("abbrechen")) { player.sendMessage(color("&7Abgebrochen.")); return; }
            ConfigurationSection npc = data.getConfigurationSection("npcs." + pending.npcId());
            if (npc == null) return;
            switch (pending.field()) {
                case "name" -> { npc.set("name", input); refreshNpc(pending.npcId()); save(); player.sendMessage(color("&aName gespeichert.")); }
                case "skin" -> {
                    if (!input.matches("[A-Za-z0-9_]{3,16}")) { player.sendMessage(color("&cUngültiger Minecraft-Name.")); openEditor(player, pending.npcId()); return; }
                    npc.set("skin-name", input);
                    refreshNpc(pending.npcId()); save();
                    player.sendMessage(color("&aSkin-Vorlage auf &e" + input + " &agesetzt."));
                }
                case "permission" -> { npc.set("edit-permission", input); save(); player.sendMessage(color("&aEditor-Recht gespeichert.")); }
                case "action" -> {
                    String[] parts = input.split("\\|", 3);
                    if (parts.length < 2 || parts[0].isBlank() || parts[1].isBlank()) {
                        player.sendMessage(color("&cFormat: Titel|Befehl|Permission")); openActionsEditor(player, pending.npcId()); return;
                    }
                    List<String> actions = npc.getStringList("actions");
                    actions.add(parts[0].trim() + "|" + parts[1].trim() + "|" +
                            (parts.length < 3 || parts[2].trim().equals("-") ? "" : parts[2].trim()));
                    npc.set("actions", actions); save(); player.sendMessage(color("&aAktion hinzugefügt."));
                }
            }
            openEditor(player, pending.npcId());
        });
    }

    @EventHandler public void onNpcEditorQuit(PlayerQuitEvent event) {
        pendingInputs.remove(event.getPlayer().getUniqueId());
    }

    private void refreshNpc(String id) {
        ConfigurationSection npc = data.getConfigurationSection("npcs." + id);
        if (npc == null) return;
        try {
            if ("PLAYER".equalsIgnoreCase(npc.getString("type", ""))) {
                int citizensId = npc.getInt("citizens-id", -1);
                Object citizensNpc = citizensId < 0 ? null : CitizensNpcBridge.byId(citizensId);
                if (citizensNpc != null) {
                    CitizensNpcBridge.setName(citizensNpc, color(npc.getString("name", "NPC")));
                    CitizensNpcBridge.setSkin(citizensNpc, npc.getString("skin-name", ""));
                }
            } else {
                Entity entity = Bukkit.getEntity(UUID.fromString(npc.getString("entity", "")));
                if (entity instanceof Villager villager) configure(villager, id);
            }
        } catch (ReflectiveOperationException | IllegalArgumentException ignored) { }
    }

    private void createPlayerNpc(Player player, String skinName) {
        if (!CitizensNpcBridge.available()) {
            player.sendMessage(color("&cSpieler-NPCs benötigen das Plugin Citizens. Installiere Citizens und starte den Server neu."));
            return;
        }
        if (!skinName.matches("[A-Za-z0-9_]{3,16}")) {
            player.sendMessage(color("&cUngültiger Minecraft-Name. Erlaubt sind 3–16 Buchstaben, Zahlen und _."));
            return;
        }
        String id = UUID.randomUUID().toString().substring(0, 8);
        String displayName = skinName;
        try {
            CitizensNpcBridge.Created created = CitizensNpcBridge.create(player.getLocation(), skinName, color(displayName));
            data.set("npcs." + id + ".type", "PLAYER");
            data.set("npcs." + id + ".skin-name", skinName);
            data.set("npcs." + id + ".citizens-id", created.id());
            data.set("npcs." + id + ".entity", created.entity().getUniqueId().toString());
            data.set("npcs." + id + ".world", player.getWorld().getName());
            data.set("npcs." + id + ".x", player.getLocation().getX());
            data.set("npcs." + id + ".y", player.getLocation().getY());
            data.set("npcs." + id + ".z", player.getLocation().getZ());
            data.set("npcs." + id + ".name", displayName);
            data.set("npcs." + id + ".edit-permission", "servertoolkit.npc.manage");
            data.set("npcs." + id + ".actions", List.of("Interagieren|menu|"));
            configurePlayerEntity(created.entity(), id);
            save();
            player.sendMessage(color("&aSpieler-NPC erstellt: &e" + id + " &7(Skin: " + skinName + ")"));
        } catch (ReflectiveOperationException | RuntimeException exception) {
            player.sendMessage(color("&cCitizens-NPC konnte nicht erstellt werden: " + exception.getClass().getSimpleName()));
            plugin.getLogger().warning("Citizens-NPC konnte nicht erstellt werden: " + exception);
        }
    }

    private void configurePlayerEntity(Entity entity, String id) {
        entity.setInvulnerable(true);
        entity.setPersistent(true);
        entity.getPersistentDataContainer().set(npcKey, PersistentDataType.STRING, id);
        entity.setCustomNameVisible(true);
        entity.setCustomName(color(data.getString("npcs." + id + ".name", "NPC")));
    }

    private void configure(Villager villager, String id) {
        villager.setAI(false);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setPersistent(true);
        villager.setRemoveWhenFarAway(false);
        try { villager.setVillagerType(Villager.Type.valueOf(data.getString("npcs." + id + ".villager-type", "PLAINS"))); }
        catch (IllegalArgumentException ignored) { villager.setVillagerType(Villager.Type.PLAINS); }
        try { villager.setProfession(Villager.Profession.valueOf(data.getString("npcs." + id + ".profession", "NONE"))); }
        catch (IllegalArgumentException ignored) { villager.setProfession(Villager.Profession.NONE); }
        villager.setCustomNameVisible(true);
        villager.getPersistentDataContainer().set(npcKey, PersistentDataType.STRING, id);
        villager.setCustomName(color(data.getString("npcs." + id + ".name", "Modus")));
        data.set("npcs." + id + ".entity", villager.getUniqueId().toString());
    }

    private List<String> defaultActions(String mode) {
        return switch (mode) {
            case "LOBBY" -> List.of("Server auswählen|servers|", "Survival spielen|server survival|", "Zurück zum Hub|hub|");
            case "LIFESTEAL" -> List.of("Lifesteal spielen|server lifesteal|", "Herzen ansehen|hearts|", "Shop öffnen|shop|");
            case "BABY" -> List.of("BABY spielen|baby role|", "Rolle wählen|baby role|");
            case "EVENT" -> List.of("Event beitreten|event join|", "Event-Info|event|");
            default -> List.of("Survival spielen|server survival|", "Shop öffnen|shop|", "Auktionshaus|ah|");
        };
    }

    private String defaultName(String mode) { return switch (mode) {
        case "LOBBY" -> "&b&lLOBBY"; case "LIFESTEAL" -> "&c&lLIFESTEAL"; case "BABY" -> "&d&lBABY"; case "EVENT" -> "&6&lEVENT"; default -> "&a&lSURVIVAL";
    }; }
    private ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material); ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(color(name)); meta.setLore(java.util.Arrays.stream(lore).map(this::color).toList()); stack.setItemMeta(meta); return stack;
    }
    private String color(String value) { return ChatColor.translateAlternateColorCodes('&', value == null ? "" : value); }
    private void save() { try { data.save(file); } catch (IOException ex) { plugin.getLogger().severe("Mode-NPC-Datei konnte nicht gespeichert werden: " + ex.getMessage()); } }
    @EventHandler public void protectDamage(EntityDamageEvent event) { if (event.getEntity().getPersistentDataContainer().has(npcKey, PersistentDataType.STRING)) event.setCancelled(true); }
    @EventHandler public void protectFire(EntityCombustEvent event) { if (event.getEntity().getPersistentDataContainer().has(npcKey, PersistentDataType.STRING)) event.setCancelled(true); }
}
