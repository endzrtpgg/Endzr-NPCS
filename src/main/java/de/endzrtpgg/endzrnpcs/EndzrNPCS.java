package de.endzrtpgg.endzrnpcs;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import com.github.retrooper.packetevents.protocol.npc.NPC;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class EndzrNPCS extends JavaPlugin implements Listener {
    private static final String PREFIX = ChatColor.GOLD + "[Endzr-NPCS] " + ChatColor.RESET;
    private final Map<String, ManagedNpc> npcs = new LinkedHashMap<>();
    private final Map<String, UUID> targets = new HashMap<>();
    private final Map<String, String> npcTargets = new HashMap<>();
    private final Map<String, Boolean> attackableOverrides = new HashMap<>();
    private boolean attackableAll = true;
    private PacketListenerAbstract interactionListener;
    private final Map<String, List<TextureProperty>> skinCache = new HashMap<>();

    @Override public void onEnable() {
        saveDefaultConfig();
        attackableAll = getConfig().getBoolean("settings.attackable-all", true);
        if (getConfig().isConfigurationSection("settings.attackable-overrides")) {
            for (String key : Objects.requireNonNull(getConfig().getConfigurationSection("settings.attackable-overrides")).getKeys(false)) {
                attackableOverrides.put(key.toLowerCase(Locale.ROOT), getConfig().getBoolean("settings.attackable-overrides." + key));
            }
        }
        loadNpcs();
        Objects.requireNonNull(getCommand("endzrnpcs")).setExecutor(this::command);
        Bukkit.getPluginManager().registerEvents(this, this);
        interactionListener = new PacketListenerAbstract() {
            @Override public void onPacketReceive(PacketReceiveEvent event) {
                if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
                WrapperPlayClientInteractEntity packet = new WrapperPlayClientInteractEntity(event);
                if (packet.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
                ManagedNpc npc = findNpcByEntityId(packet.getEntityId());
                if (npc == null) return;
                event.setCancelled(true);
                Player attacker = event.getPlayer();
                if (attacker == null) return;
                Bukkit.getScheduler().runTask(EndzrNPCS.this, () -> handleNpcHit(attacker, npc));
            }
        };
        PacketEvents.getAPI().getEventManager().registerListener(interactionListener);
        for (Player player : Bukkit.getOnlinePlayers()) spawnFor(player);
        Bukkit.getScheduler().runTaskTimer(this, this::tickAi, 5L, 5L);
        getLogger().info("Endzr-NPCS enabled. PacketEvents is providing player-NPC packets.");
    }

    @Override public void onDisable() {
        if (interactionListener != null) PacketEvents.getAPI().getEventManager().unregisterListener(interactionListener);
        for (Player player : Bukkit.getOnlinePlayers()) despawnFor(player);
        saveNpcs();
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(this, () -> spawnFor(event.getPlayer()));
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        despawnFor(event.getPlayer());
    }

    @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) {
        despawnFor(event.getPlayer());
        spawnFor(event.getPlayer());
    }

    private boolean command(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("endzrnpcs.admin")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Keine Berechtigung.");
            return true;
        }
        if (args.length == 0) { help(sender); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage(PREFIX + "Nur Spieler können NPCs erstellen."); return true; }
                if (args.length >= 3 && args[1].equalsIgnoreCase("random")) {
                    int amount;
                    try { amount = Integer.parseInt(args[2]); } catch (NumberFormatException ex) { sender.sendMessage(PREFIX + ChatColor.RED + "Ungültige Anzahl."); return true; }
                    if (amount < 1 || amount > 25) { sender.sendMessage(PREFIX + "Erlaubt sind 1 bis 25 NPCs."); return true; }
                    for (int i = 0; i < amount; i++) createNpc(player, randomName(), randomSkinSource());
                    sender.sendMessage(PREFIX + ChatColor.GREEN + amount + " NPC(s) erstellt.");
                } else if (args.length >= 2) {
                    if (!validName(args[1])) { sender.sendMessage(PREFIX + ChatColor.RED + "Name: 1–16 Zeichen, nur Buchstaben, Zahlen und _."); return true; }
                    if (npcs.containsKey(args[1].toLowerCase(Locale.ROOT))) { sender.sendMessage(PREFIX + ChatColor.RED + "Name existiert bereits."); return true; }
                    createNpc(player, args[1], player.getName());
                    sender.sendMessage(PREFIX + ChatColor.GREEN + "NPC " + args[1] + " erstellt.");
                } else sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS create <Name> oder create random <Anzahl>");
            }
            case "remove" -> {
                if (args.length < 2) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS remove <Name|all>"); return true; }
                if (args[1].equalsIgnoreCase("all")) {
                    int count = npcs.size();
                    for (ManagedNpc npc : npcs.values()) despawnEverywhere(npc);
                    npcs.clear(); targets.clear(); npcTargets.clear(); attackableOverrides.clear(); saveNpcs();
                    sender.sendMessage(PREFIX + ChatColor.GREEN + count + " NPC(s) entfernt.");
                } else {
                    ManagedNpc npc = npcs.remove(args[1].toLowerCase(Locale.ROOT));
                    if (npc == null) sender.sendMessage(PREFIX + ChatColor.RED + "NPC nicht gefunden.");
                    else { despawnEverywhere(npc); targets.remove(npc.name.toLowerCase(Locale.ROOT)); attackableOverrides.remove(npc.name.toLowerCase(Locale.ROOT)); saveNpcs(); sender.sendMessage(PREFIX + "NPC entfernt."); }
                }
            }
            case "target" -> {
                if (args.length < 3) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS target <NPC> <Spieler|NPC|none>"); return true; }
                ManagedNpc npc = npcs.get(args[1].toLowerCase(Locale.ROOT));
                if (npc == null) { sender.sendMessage(PREFIX + ChatColor.RED + "NPC nicht gefunden."); return true; }
                if (args[2].equalsIgnoreCase("none")) { targets.remove(npc.name.toLowerCase(Locale.ROOT)); npcTargets.remove(npc.name.toLowerCase(Locale.ROOT)); sender.sendMessage(PREFIX + "Ziel entfernt; NPC streift wieder umher."); return true; }
                Player target = Bukkit.getPlayerExact(args[2]);
                if (target != null) {
                    targets.put(npc.name.toLowerCase(Locale.ROOT), target.getUniqueId());
                    npcTargets.remove(npc.name.toLowerCase(Locale.ROOT));
                    sender.sendMessage(PREFIX + "Spielerziel gesetzt: " + target.getName());
                    return true;
                }
                ManagedNpc targetNpc = npcs.get(args[2].toLowerCase(Locale.ROOT));
                if (targetNpc == null || targetNpc == npc) { sender.sendMessage(PREFIX + ChatColor.RED + "Spieler oder anderer NPC nicht gefunden."); return true; }
                targets.remove(npc.name.toLowerCase(Locale.ROOT));
                npcTargets.put(npc.name.toLowerCase(Locale.ROOT), targetNpc.name.toLowerCase(Locale.ROOT));
                sender.sendMessage(PREFIX + "NPC-Ziel gesetzt: " + targetNpc.name);
            }
            case "targetall" -> {
                if (args.length < 2) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS targetall <Spieler|none>"); return true; }
                if (args[1].equalsIgnoreCase("none")) { targets.clear(); npcTargets.clear(); sender.sendMessage(PREFIX + "Alle Bewegungsziele entfernt."); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { sender.sendMessage(PREFIX + ChatColor.RED + "Spieler ist nicht online."); return true; }
                for (ManagedNpc npc : npcs.values()) targets.put(npc.name.toLowerCase(Locale.ROOT), target.getUniqueId());
                sender.sendMessage(PREFIX + "Alle NPCs bewegen sich auf " + target.getName() + " zu.");
            }
            case "kit" -> {
                if (args.length < 2 || !args[1].equalsIgnoreCase("giveall")) {
                    sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS Kit giveall");
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(PREFIX + "Nur Spieler können ihr Inventar als NPC-Kit verteilen.");
                    return true;
                }
                for (ManagedNpc npc : npcs.values()) applyKit(npc, player);
                saveNpcs();
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Dein Inventar wurde auf " + npcs.size() + " NPC(s) übertragen und gespeichert.");
            }
            case "attackable" -> {
                if (args.length < 3) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS attackable <NPC> <all|none>"); return true; }
                String key = args[1].toLowerCase(Locale.ROOT);
                if (!npcs.containsKey(key)) { sender.sendMessage(PREFIX + ChatColor.RED + "NPC nicht gefunden."); return true; }
                if (!args[2].equalsIgnoreCase("all") && !args[2].equalsIgnoreCase("none")) { sender.sendMessage(PREFIX + "Erlaubt: all oder none."); return true; }
                attackableOverrides.put(key, args[2].equalsIgnoreCase("all"));
                saveNpcs();
                sender.sendMessage(PREFIX + "Angreifbarkeit für " + npcs.get(key).name + ": " + args[2]);
            }
            case "attackableall" -> {
                if (args.length < 2 || (!args[1].equalsIgnoreCase("all") && !args[1].equalsIgnoreCase("none"))) {
                    sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS attackableall <all|none>"); return true;
                }
                attackableAll = args[1].equalsIgnoreCase("all");
                saveNpcs();
                sender.sendMessage(PREFIX + "Standard-Angreifbarkeit: " + args[1] + ". Einzelne NPC-Einstellungen bleiben bestehen.");
            }
            case "reload" -> {
                for (ManagedNpc npc : npcs.values()) despawnEverywhere(npc);
                npcs.clear();
                targets.clear();
                npcTargets.clear();
                attackableOverrides.clear();
                reloadConfig();
                attackableAll = getConfig().getBoolean("settings.attackable-all", true);
                if (getConfig().isConfigurationSection("settings.attackable-overrides")) {
                    for (String key : Objects.requireNonNull(getConfig().getConfigurationSection("settings.attackable-overrides")).getKeys(false)) {
                        attackableOverrides.put(key.toLowerCase(Locale.ROOT), getConfig().getBoolean("settings.attackable-overrides." + key));
                    }
                }
                loadNpcs();
                for (Player online : Bukkit.getOnlinePlayers()) spawnFor(online);
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Konfiguration neu geladen; NPCs wurden einmalig wiederhergestellt.");
            }
            default -> help(sender);
        }
        return true;
    }

    private void applyKit(ManagedNpc npc, Player source) {
        org.bukkit.inventory.PlayerInventory inventory = source.getInventory();
        npc.packetNpc.setMainHand(toPacketItem(inventory.getItemInMainHand()));
        npc.packetNpc.setOffHand(toPacketItem(inventory.getItemInOffHand()));
        npc.packetNpc.setHelmet(toPacketItem(inventory.getHelmet()));
        npc.packetNpc.setChestplate(toPacketItem(inventory.getChestplate()));
        npc.packetNpc.setLeggings(toPacketItem(inventory.getLeggings()));
        npc.packetNpc.setBoots(toPacketItem(inventory.getBoots()));
        npc.packetNpc.updateEquipment();
        npc.kit = new org.bukkit.inventory.ItemStack[] {cloneItem(inventory.getItemInMainHand()), cloneItem(inventory.getItemInOffHand()), cloneItem(inventory.getHelmet()), cloneItem(inventory.getChestplate()), cloneItem(inventory.getLeggings()), cloneItem(inventory.getBoots())};
    }

    private org.bukkit.inventory.ItemStack cloneItem(org.bukkit.inventory.ItemStack item) { return item == null ? null : item.clone(); }

    private com.github.retrooper.packetevents.protocol.item.ItemStack toPacketItem(org.bukkit.inventory.ItemStack item) {
        if (item == null || item.getType().isAir()) return com.github.retrooper.packetevents.protocol.item.ItemStack.EMPTY;
        return SpigotConversionUtil.fromBukkitItemStack(item);
    }

    private void loadKit(ManagedNpc npc, String path) {
        npc.kit = new org.bukkit.inventory.ItemStack[] {getConfig().getItemStack(path + "kit.main"), getConfig().getItemStack(path + "kit.off"), getConfig().getItemStack(path + "kit.helmet"), getConfig().getItemStack(path + "kit.chestplate"), getConfig().getItemStack(path + "kit.leggings"), getConfig().getItemStack(path + "kit.boots")};
        npc.packetNpc.setMainHand(toPacketItem(npc.kit[0]));
        npc.packetNpc.setOffHand(toPacketItem(npc.kit[1]));
        npc.packetNpc.setHelmet(toPacketItem(npc.kit[2]));
        npc.packetNpc.setChestplate(toPacketItem(npc.kit[3]));
        npc.packetNpc.setLeggings(toPacketItem(npc.kit[4]));
        npc.packetNpc.setBoots(toPacketItem(npc.kit[5]));
    }

    private List<TextureProperty> fetchSkin(String username) {
        String key = username.toLowerCase(Locale.ROOT);
        if (skinCache.containsKey(key)) return skinCache.get(key);
        List<TextureProperty> properties = new ArrayList<>();
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL("https://api.mojang.com/users/profiles/minecraft/" + username).openConnection();
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(2500);
            connection.setRequestProperty("User-Agent", "Endzr-NPCS/1.0");
            String profileJson = new String(connection.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int idKey = profileJson.indexOf("\"id\"");
            int idStart = idKey < 0 ? -1 : profileJson.indexOf('"', profileJson.indexOf(':', idKey) + 1);
            int idEnd = idStart < 0 ? -1 : profileJson.indexOf('"', idStart + 1);
            if (idStart < 0 || idEnd < 0) return properties;
            String id = profileJson.substring(idStart + 1, idEnd);
            connection.disconnect();
            connection = (HttpURLConnection) new URL("https://sessionserver.mojang.com/session/minecraft/profile/" + id + "?unsigned=false").openConnection();
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(2500);
            connection.setRequestProperty("User-Agent", "Endzr-NPCS/1.0");
            String sessionJson = new String(connection.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int textureKey = sessionJson.indexOf("\"name\":\"textures\"");
            int valueKey = textureKey < 0 ? -1 : sessionJson.indexOf("\"value\"", textureKey);
            int valueStart = valueKey < 0 ? -1 : sessionJson.indexOf('"', sessionJson.indexOf(':', valueKey) + 1);
            int valueEnd = valueStart < 0 ? -1 : sessionJson.indexOf('"', valueStart + 1);
            int sigKey = textureKey < 0 ? -1 : sessionJson.indexOf("\"signature\"", textureKey);
            int sigStart = sigKey < 0 ? -1 : sessionJson.indexOf('"', sessionJson.indexOf(':', sigKey) + 1);
            int sigEnd = sigStart < 0 ? -1 : sessionJson.indexOf('"', sigStart + 1);
            if (valueStart >= 0 && valueEnd > valueStart) {
                String signature = sigStart >= 0 && sigEnd > sigStart ? sessionJson.substring(sigStart + 1, sigEnd) : null;
                properties.add(new TextureProperty("textures", sessionJson.substring(valueStart + 1, valueEnd), signature));
            }
        } catch (Exception ex) {
            getLogger().fine("Skin konnte für " + username + " nicht geladen werden: " + ex.getMessage());
        } finally {
            if (connection != null) connection.disconnect();
        }
        skinCache.put(key, properties);
        return properties;
    }

    private void createNpc(Player creator, String name, String skinSource) {
        int entityId = ThreadLocalRandom.current().nextInt(1_000_000, Integer.MAX_VALUE);
        while (containsEntityId(entityId)) entityId = ThreadLocalRandom.current().nextInt(1_000_000, Integer.MAX_VALUE);
        UUID uuid = UUID.randomUUID();
        UserProfile profile = new UserProfile(uuid, name);
        List<TextureProperty> skin = fetchSkin(skinSource);
        if (!skin.isEmpty()) profile.setTextureProperties(skin);
        NPC packetNpc = new NPC(profile, entityId, Component.text(name));
        packetNpc.setNameColor(NamedTextColor.WHITE);
        ManagedNpc managed = new ManagedNpc(name, creator.getLocation().clone(), packetNpc);
        managed.skinSource = skinSource;
        npcs.put(name.toLowerCase(Locale.ROOT), managed);
        for (Player viewer : Bukkit.getOnlinePlayers()) if (viewer.getWorld().equals(creator.getWorld())) spawnFor(viewer, managed);
        saveNpcs();
    }

    private void spawnFor(Player viewer) {
        for (ManagedNpc npc : npcs.values()) spawnFor(viewer, npc);
    }

    private void spawnFor(Player viewer, ManagedNpc npc) {
        if (!viewer.getWorld().equals(npc.location.getWorld())) return;
        Object channel = PacketEvents.getAPI().getPlayerManager().getChannel(viewer);
        npc.packetNpc.setLocation(packetLocation(npc.location));
        npc.packetNpc.spawn(channel);
        npc.packetNpc.updateEquipment();
    }

    private void despawnFor(Player viewer) {
        Object channel = PacketEvents.getAPI().getPlayerManager().getChannel(viewer);
        for (ManagedNpc npc : npcs.values()) {
            if (npc.packetNpc.hasSpawned(channel)) {
                npc.packetNpc.despawn(channel);
                PacketEvents.getAPI().getProtocolManager().sendPacket(channel,
                        new WrapperPlayServerPlayerInfoRemove(npc.packetNpc.getProfile().getUUID()));
            }
        }
    }

    private void despawnEverywhere(ManagedNpc npc) {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            Object channel = PacketEvents.getAPI().getPlayerManager().getChannel(viewer);
            if (npc.packetNpc.hasSpawned(channel)) {
                npc.packetNpc.despawn(channel);
                PacketEvents.getAPI().getProtocolManager().sendPacket(channel,
                        new WrapperPlayServerPlayerInfoRemove(npc.packetNpc.getProfile().getUUID()));
            }
        }
    }

    private ManagedNpc findNpcByEntityId(int entityId) {
        for (ManagedNpc npc : npcs.values()) if (npc.packetNpc.getId() == entityId) return npc;
        return null;
    }

    private void handleNpcHit(Player attacker, ManagedNpc npc) {
        if (!attacker.isOnline() || !npcs.containsKey(npc.name.toLowerCase(Locale.ROOT))) return;
        String key = npc.name.toLowerCase(Locale.ROOT);
        boolean canBeHit = attackableOverrides.getOrDefault(key, attackableAll);
        if (!canBeHit) {
            attacker.sendMessage(PREFIX + ChatColor.RED + "Dieser NPC kann nicht angegriffen werden.");
            return;
        }
        if (!attacker.getWorld().equals(npc.location.getWorld()) || attacker.getLocation().distanceSquared(npc.location) > 25) return;
        double damage = Math.max(1.0, attacker.getAttackCooldown() * 4.0);
        npc.health -= damage;
        attacker.sendMessage(PREFIX + ChatColor.YELLOW + npc.name + ": " + Math.max(0, (int) Math.ceil(npc.health)) + "/20 HP");
        if (npc.health <= 0) {
            despawnEverywhere(npc);
            npcs.remove(key);
            targets.remove(key);
            attackableOverrides.remove(key);
            saveNpcs();
            attacker.sendMessage(PREFIX + ChatColor.GREEN + npc.name + " wurde besiegt.");
        }
    }

    private void tickAi() {
        for (ManagedNpc npc : npcs.values()) {
            String npcKey = npc.name.toLowerCase(Locale.ROOT);
            UUID targetId = targets.get(npcKey);
            Player target = targetId == null ? null : Bukkit.getPlayer(targetId);
            String npcTargetKey = npcTargets.get(npcKey);
            ManagedNpc targetNpc = npcTargetKey == null ? null : npcs.get(npcTargetKey);
            // Targets are exclusively assigned by commands; no automatic target selection.
            if (target != null && target.getWorld().equals(npc.location.getWorld()) && !target.isDead()) {
                double distance = npc.location.distanceSquared(target.getLocation());
                if (distance > 2.8 * 2.8) moveToward(npc, target.getLocation());
                else if (System.currentTimeMillis() - npc.lastAttack >= 1000) {
                    target.damage(2.0);
                    npc.lastAttack = System.currentTimeMillis();
                }
            } else if (targetNpc != null && targetNpc != npc && targetNpc.location.getWorld().equals(npc.location.getWorld())) {
                double distance = npc.location.distanceSquared(targetNpc.location);
                if (distance > 2.8 * 2.8) moveToward(npc, targetNpc.location);
                else if (System.currentTimeMillis() - npc.lastAttack >= 1000) {
                    targetNpc.health -= 2.0;
                    npc.lastAttack = System.currentTimeMillis();
                    if (targetNpc.health <= 0) {
                        despawnEverywhere(targetNpc);
                        npcs.remove(npcTargetKey);
                        targets.remove(npcTargetKey);
                        npcTargets.remove(npcTargetKey);
                        npcTargets.values().removeIf(npcTargetKey::equals);
                        attackableOverrides.remove(npcTargetKey);
                        saveNpcs();
                    }
                }
            } else {
                if (targetId != null) targets.remove(npcKey);
                if (npcTargetKey != null) npcTargets.remove(npcKey);
                if (npc.destination == null || npc.location.distanceSquared(npc.destination) < 1.5) npc.destination = randomDestination(npc.location);
                if (npc.destination != null) moveToward(npc, npc.destination);
            }
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                Object channel = PacketEvents.getAPI().getPlayerManager().getChannel(viewer);
                if (viewer.getWorld().equals(npc.location.getWorld()) && npc.packetNpc.hasSpawned(channel)) {
                    npc.packetNpc.updateLocation(packetLocation(npc.location));
                }
            }
        }
    }

    private void moveToward(ManagedNpc npc, org.bukkit.Location destination) {
        Vector base = destination.toVector().subtract(npc.location.toVector());
        base.setY(0);
        if (base.lengthSquared() < 0.0001) return;
        base.normalize();
        // Try the direct route first, then side-steps to get around simple obstacles.
        double[] angles = {0, 35, -35, 70, -70, 110, -110, 180};
        for (double angle : angles) {
            Vector direction = base.clone().rotateAroundY(Math.toRadians(angle)).multiply(0.16);
            org.bukkit.Location next = npc.location.clone().add(direction);
            Block floor = next.clone().subtract(0, 1, 0).getBlock();
            Block feet = next.getBlock();
            Block head = next.clone().add(0, 1, 0).getBlock();
            if ((!feet.isPassable() || !head.isPassable()) && floor.getType().isSolid()) {
                next.add(0, 1, 0);
                floor = next.clone().subtract(0, 1, 0).getBlock();
                feet = next.getBlock();
                head = next.clone().add(0, 1, 0).getBlock();
            }
            if (safeGround(floor) && feet.isPassable() && head.isPassable()
                    && feet.getType() != Material.WATER && feet.getType() != Material.LAVA
                    && head.getType() != Material.WATER && head.getType() != Material.LAVA) {
                npc.location.setX(next.getX());
                npc.location.setY(next.getY());
                npc.location.setZ(next.getZ());
                npc.location.setYaw((float) Math.toDegrees(Math.atan2(-direction.getX(), direction.getZ())));
                return;
            }
        }
        // No safe adjacent step: abandon the current wandering destination and retry elsewhere.
        if (npc.destination != null) npc.destination = randomDestination(npc.location);
    }

    private org.bukkit.Location randomDestination(org.bukkit.Location origin) {
        World world = origin.getWorld();
        if (world == null) return null;
        for (int i = 0; i < 12; i++) {
            int x = origin.getBlockX() + ThreadLocalRandom.current().nextInt(-8, 9);
            int z = origin.getBlockZ() + ThreadLocalRandom.current().nextInt(-8, 9);
            int y = world.getHighestBlockYAt(x, z);
            Block floor = world.getBlockAt(x, y, z);
            if (safeGround(floor) && world.getBlockAt(x, y + 1, z).isPassable()
                    && world.getBlockAt(x, y + 2, z).isPassable()) return new org.bukkit.Location(world, x + .5, y + 1, z + .5);
        }
        return null;
    }

    private boolean safeGround(Block block) {
        Material type = block.getType();
        return type.isSolid() && type != Material.LAVA && type != Material.MAGMA_BLOCK
                && type != Material.FIRE && type != Material.SOUL_FIRE
                && type != Material.CAMPFIRE && type != Material.SOUL_CAMPFIRE;
    }

    private boolean containsEntityId(int id) {
        for (ManagedNpc npc : npcs.values()) if (npc.packetNpc.getId() == id) return true;
        return false;
    }

    private com.github.retrooper.packetevents.protocol.world.Location packetLocation(org.bukkit.Location loc) {
        return new com.github.retrooper.packetevents.protocol.world.Location(loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
    }

    private void loadNpcs() {
        if (!getConfig().isConfigurationSection("npcs")) return;
        for (String key : Objects.requireNonNull(getConfig().getConfigurationSection("npcs")).getKeys(false)) {
            String path = "npcs." + key + ".";
            World world = Bukkit.getWorld(getConfig().getString(path + "world", ""));
            if (world == null) continue;
            try {
                String name = getConfig().getString(path + "name", key);
                UUID uuid = UUID.fromString(getConfig().getString(path + "uuid"));
                int entityId = getConfig().getInt(path + "entity-id");
                org.bukkit.Location location = new org.bukkit.Location(world,
                        getConfig().getDouble(path + "x"), getConfig().getDouble(path + "y"),
                        getConfig().getDouble(path + "z"), (float) getConfig().getDouble(path + "yaw"),
                        (float) getConfig().getDouble(path + "pitch"));
                UserProfile profile = new UserProfile(uuid, name);
                String skinSource = getConfig().getString(path + "skin-source", "Steve");
                List<TextureProperty> skin = fetchSkin(skinSource);
                if (!skin.isEmpty()) profile.setTextureProperties(skin);
                NPC packetNpc = new NPC(profile, entityId, Component.text(name));
                packetNpc.setNameColor(NamedTextColor.WHITE);
                ManagedNpc managed = new ManagedNpc(name, location, packetNpc);
                managed.skinSource = skinSource;
                managed.health = Math.max(0.0, Math.min(20.0, getConfig().getDouble(path + "health", 20.0)));
                loadKit(managed, path);
                npcs.put(key.toLowerCase(Locale.ROOT), managed);
            } catch (RuntimeException ex) {
                getLogger().warning("NPC-Daten konnten nicht geladen werden: " + key);
            }
        }
    }

    private void saveNpcs() {
        getConfig().set("npcs", null);
        getConfig().set("settings.attackable-all", attackableAll);
        getConfig().set("settings.attackable-overrides", null);
        for (Map.Entry<String, Boolean> setting : attackableOverrides.entrySet()) {
            getConfig().set("settings.attackable-overrides." + setting.getKey(), setting.getValue());
        }
        for (Map.Entry<String, ManagedNpc> entry : npcs.entrySet()) {
            ManagedNpc npc = entry.getValue();
            String path = "npcs." + entry.getKey() + ".";
            getConfig().set(path + "name", npc.name);
            getConfig().set(path + "skin-source", npc.skinSource);
            getConfig().set(path + "uuid", npc.packetNpc.getProfile().getUUID().toString());
            getConfig().set(path + "entity-id", npc.packetNpc.getId());
            getConfig().set(path + "world", npc.location.getWorld().getName());
            getConfig().set(path + "x", npc.location.getX()); getConfig().set(path + "y", npc.location.getY());
            getConfig().set(path + "z", npc.location.getZ()); getConfig().set(path + "yaw", npc.location.getYaw());
            getConfig().set(path + "pitch", npc.location.getPitch());
            getConfig().set(path + "health", npc.health);
            String[] slots = {"main", "off", "helmet", "chestplate", "leggings", "boots"};
            for (int i = 0; i < slots.length; i++) getConfig().set(path + "kit." + slots[i], npc.kit[i]);
        }
        saveConfig();
    }

    private boolean validName(String name) { return name.matches("[A-Za-z0-9_]{1,16}"); }

    private String randomSkinSource() {
        // Public Minecraft accounts used as skin sources; each NPC independently picks one.
        String[] skins = {
                "Notch", "jeb_", "Dinnerbone", "_Grumm", "Searge",
                "Technoblade", "Dream", "GeorgeNotFound", "Sapnap", "BadBoyHalo",
                "TommyInnit", "Tubbo", "Ranboo", "Philza", "CaptainSparklez",
                "DanTDM", "Stampy", "MumboJumbo", "Grian", "GoodTimesWithScar",
                "Aphmau", "ItsFunneh", "Preston", "PopularMMOs", "Vikkstar123",
                "Skeppy", "BajanCanadian", "AntVenom", "TheOrionSound", "SmallishBeans"
        };
        return skins[ThreadLocalRandom.current().nextInt(skins.length)];
    }

    private String randomName() {
        String[] a = {"Ender","Pixel","Block","Craft","Shadow","Frost","Nova","Lunar","Echo","Storm"};
        String[] b = {"Fox","Knight","Miner","Rider","Wolf","Byte","Ninja","Builder","Spark","Ghost"};
        String candidate;
        do { candidate = a[ThreadLocalRandom.current().nextInt(a.length)] + b[ThreadLocalRandom.current().nextInt(b.length)] + ThreadLocalRandom.current().nextInt(10, 99); }
        while (npcs.containsKey(candidate.toLowerCase(Locale.ROOT)));
        return candidate;
    }

    private void help(CommandSender sender) {
        sender.sendMessage(PREFIX + ChatColor.YELLOW + "Befehle:");
        sender.sendMessage("/EndzrNPCS create <Name> | create random <Anzahl>");
        sender.sendMessage("/EndzrNPCS remove <Name|all> | reload");
        sender.sendMessage("/EndzrNPCS target <NPC> <Spieler|none> | targetall <Spieler|none>");
        sender.sendMessage("/EndzrNPCS Kit giveall");
        sender.sendMessage("/EndzrNPCS attackable <NPC> <all|none> | attackableall <all|none>");
    }

    private static final class ManagedNpc {
        private final String name;
        private final org.bukkit.Location location;
        private final NPC packetNpc;
        private org.bukkit.Location destination;
        private long lastAttack;
        private double health = 20.0;
        private org.bukkit.inventory.ItemStack[] kit = new org.bukkit.inventory.ItemStack[6];
        private String skinSource = "Steve";
        private ManagedNpc(String name, org.bukkit.Location location, NPC packetNpc) {
            this.name = name; this.location = location; this.packetNpc = packetNpc;
        }
    }
}
