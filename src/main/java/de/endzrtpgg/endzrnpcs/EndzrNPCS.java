package de.endzrtpgg.endzrnpcs;

import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.ai.NavigatorParameters;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class EndzrNPCS extends JavaPlugin implements Listener, TabCompleter {
    private static final String PREFIX = ChatColor.GOLD + "[Endzr-NPCS] " + ChatColor.RESET;
    private static final String[] SKINS = {"Notch", "jeb_", "Technoblade", "Dream", "Steve", "Alex", "MHF_Steve", "MHF_Alex"};
    private final Map<Integer, Boolean> attackable = new HashMap<>();
    private final Map<Integer, UUID> targets = new HashMap<>();
    private final Set<Integer> managed = new LinkedHashSet<>();
    private NPCRegistry registry;

    @Override public void onEnable() {
        saveDefaultConfig();
        registry = CitizensAPI.getNPCRegistry();
        loadManaged();
        Objects.requireNonNull(getCommand("endzrnpcs")).setExecutor(this::command);
        Objects.requireNonNull(getCommand("endzrnpcs")).setTabCompleter(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tickCombat, 20L, 20L);
        getLogger().info("Endzr-NPCS enabled with Citizens player-NPC support.");
    }

    @Override public void onDisable() { saveManaged(); }

    private void loadManaged() {
        for (String id : getConfig().getStringList("managed-npcs")) {
            try {
                int numericId = Integer.parseInt(id);
                NPC npc = registry.getById(numericId);
                if (npc != null) managed.add(numericId);
            } catch (NumberFormatException ignored) { }
        }
        for (String id : getConfig().getStringList("protected-npcs")) {
            try { attackable.put(Integer.parseInt(id), false); } catch (NumberFormatException ignored) { }
        }
    }

    private void saveManaged() {
        getConfig().set("managed-npcs", managed.stream().map(String::valueOf).toList());
        getConfig().set("protected-npcs", attackable.entrySet().stream().filter(e -> !e.getValue()).map(e -> String.valueOf(e.getKey())).toList());
        saveConfig();
    }

    private boolean command(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("endzrnpcs.admin")) { sender.sendMessage(PREFIX + ChatColor.RED + "Keine Berechtigung."); return true; }
        if (args.length == 0) { help(sender); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (!(sender instanceof Player player)) { sender.sendMessage(PREFIX + "Nur Spieler können NPCs hier erstellen."); return true; }
                if (args.length >= 3 && args[1].equalsIgnoreCase("random")) {
                    int amount;
                    try { amount = Integer.parseInt(args[2]); } catch (NumberFormatException ex) { sender.sendMessage(PREFIX + ChatColor.RED + "Anzahl muss eine Zahl sein."); return true; }
                    if (amount < 1 || amount > 25) { sender.sendMessage(PREFIX + ChatColor.RED + "Erlaubt sind 1 bis 25 NPCs pro Aufruf."); return true; }
                    for (int i = 0; i < amount; i++) createNpc(player.getLocation(), randomName(), randomSkin());
                    sender.sendMessage(PREFIX + ChatColor.GREEN + amount + " NPC(s) erstellt.");
                } else if (args.length >= 2) {
                    if (findNpc(args[1]) != null) { sender.sendMessage(PREFIX + ChatColor.RED + "Ein NPC mit diesem Namen existiert bereits."); return true; }
                    NPC npc = createNpc(player.getLocation(), args[1], args[1]);
                    sender.sendMessage(PREFIX + ChatColor.GREEN + "NPC " + npc.getName() + " erstellt (ID " + npc.getId() + ").");
                } else sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS create <Name> oder create random <Anzahl>");
            }
            case "remove" -> {
                if (args.length < 2) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS remove <Name|all>"); return true; }
                if (args[1].equalsIgnoreCase("all")) {
                    int count = 0;
                    for (int id : new ArrayList<>(managed)) { NPC npc = registry.getById(id); if (npc != null) { npc.destroy(); count++; } }
                    managed.clear(); attackable.clear(); targets.clear(); saveManaged();
                    sender.sendMessage(PREFIX + ChatColor.GREEN + count + " verwaltete NPC(s) entfernt. Andere Entities bleiben unberührt.");
                } else {
                    NPC npc = findNpc(args[1]);
                    if (npc == null) sender.sendMessage(PREFIX + ChatColor.RED + "NPC nicht gefunden.");
                    else { int id = npc.getId(); npc.destroy(); managed.remove(id); attackable.remove(id); targets.remove(id); saveManaged(); sender.sendMessage(PREFIX + ChatColor.GREEN + "NPC entfernt."); }
                }
            }
            case "target" -> {
                if (args.length < 3) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS target <NPC> <Spieler|NPC|none>"); return true; }
                NPC npc = findNpc(args[1]);
                if (npc == null) { sender.sendMessage(PREFIX + ChatColor.RED + "NPC nicht gefunden."); return true; }
                if (args[2].equalsIgnoreCase("none")) { targets.remove(npc.getId()); npc.getNavigator().cancelNavigation(); sender.sendMessage(PREFIX + "Ziel entfernt."); return true; }
                Entity target = resolveTarget(args[2]);
                if (target == null) { sender.sendMessage(PREFIX + ChatColor.RED + "Spieler/NPC nicht gefunden."); return true; }
                targets.put(npc.getId(), target.getUniqueId()); navigate(npc, target); sender.sendMessage(PREFIX + "Ziel gesetzt: " + args[2]);
            }
            case "targetall" -> {
                if (args.length < 2) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS targetall <Spieler|none>"); return true; }
                if (args[1].equalsIgnoreCase("none")) { for (int id : managed) { targets.remove(id); NPC n=registry.getById(id); if(n!=null)n.getNavigator().cancelNavigation(); } sender.sendMessage(PREFIX + "Alle Ziele entfernt."); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { sender.sendMessage(PREFIX + ChatColor.RED + "Spieler ist nicht online."); return true; }
                for (int id : managed) { NPC n=registry.getById(id); if(n!=null){targets.put(id,target.getUniqueId());navigate(n,target);} }
                sender.sendMessage(PREFIX + "Alle NPCs verfolgen " + target.getName() + ".");
            }
            case "attackable" -> {
                if (args.length < 3) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS attackable <NPC> <all|none>"); return true; }
                NPC npc = findNpc(args[1]);
                if (npc == null) { sender.sendMessage(PREFIX + ChatColor.RED + "NPC nicht gefunden."); return true; }
                boolean allowed = args[2].equalsIgnoreCase("all");
                if (!allowed && !args[2].equalsIgnoreCase("none")) { sender.sendMessage(PREFIX + "Erlaubt: all oder none."); return true; }
                attackable.put(npc.getId(), allowed); saveManaged();
                sender.sendMessage(PREFIX + (allowed ? ChatColor.GREEN + "NPC ist angreifbar." : ChatColor.YELLOW + "NPC ist geschützt."));
            }
            case "attackableall" -> {
                if (args.length < 2 || !(args[1].equalsIgnoreCase("all") || args[1].equalsIgnoreCase("none"))) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS attackableall <all|none>"); return true; }
                boolean allowed = args[1].equalsIgnoreCase("all");
                for (int id : managed) attackable.put(id, allowed);
                saveManaged(); sender.sendMessage(PREFIX + "Angriffsregel für alle NPCs aktualisiert.");
            }
            case "kit" -> {
                if (args.length < 2 || !args[1].equalsIgnoreCase("giveall")) { sender.sendMessage(PREFIX + "Nutzung: /EndzrNPCS Kit giveall"); return true; }
                if (!(sender instanceof Player player)) { sender.sendMessage(PREFIX + "Nur Spieler können ihr Inventar kopieren."); return true; }
                int count = 0;
                for (int id : managed) { NPC npc=registry.getById(id); if(npc!=null && npc.isSpawned() && npc.getEntity() instanceof Player fake) { copyInventory(player.getInventory(), fake.getInventory()); count++; } }
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Inventar an " + count + " NPC(s) kopiert.");
            }
            case "reload" -> { reloadConfig(); loadManaged(); sender.sendMessage(PREFIX + ChatColor.GREEN + "Konfiguration neu geladen."); }
            default -> help(sender);
        }
        return true;
    }

    private NPC createNpc(Location location, String name, String skin) {
        NPC npc = registry.createNPC(EntityType.PLAYER, name);
        npc.getOrAddTrait(SkinTrait.class).setSkinName(skin, true);
        npc.spawn(location);
        NavigatorParameters params = npc.getNavigator().getDefaultParameters();
        params.baseSpeed(1.15f).avoidWater(true).range(48).attackRange(2.6).attackDelayTicks(20);
        managed.add(npc.getId()); attackable.putIfAbsent(npc.getId(), true); saveManaged();
        return npc;
    }

    private void navigate(NPC npc, Entity target) {
        if (npc.isSpawned() && target.isValid() && !target.isDead()) {
            npc.getNavigator().getDefaultParameters().avoidWater(true).baseSpeed(1.15f).attackRange(2.6).attackDelayTicks(20);
            npc.getNavigator().setTarget(target, true);
        }
    }

    private void tickCombat() {
        for (int id : new ArrayList<>(managed)) {
            NPC npc = registry.getById(id);
            if (npc == null || !npc.isSpawned()) continue;
            UUID targetId = targets.get(id);
            Entity target = targetId == null ? null : Bukkit.getEntity(targetId);
            if (target != null && target.isValid() && !target.isDead()) {
                if (!npc.getNavigator().isNavigating()) navigate(npc, target);
                continue;
            }
            if (targetId != null) targets.remove(id);
            Entity nearest = null; double best = 18 * 18;
            for (Player player : npc.getEntity().getWorld().getPlayers()) {
                double distance = player.getLocation().distanceSquared(npc.getEntity().getLocation());
                if (distance < best) { best = distance; nearest = player; }
            }
            if (nearest != null) navigate(npc, nearest);
            else if (!npc.getNavigator().isNavigating()) wander(npc);
        }
    }

    private void wander(NPC npc) {
        if (!npc.isSpawned() || npc.getEntity() == null) return;
        Location origin = npc.getEntity().getLocation();
        World world = origin.getWorld();
        if (world == null) return;
        for (int attempt = 0; attempt < 8; attempt++) {
            int x = origin.getBlockX() + ThreadLocalRandom.current().nextInt(-9, 10);
            int z = origin.getBlockZ() + ThreadLocalRandom.current().nextInt(-9, 10);
            int y = world.getHighestBlockYAt(x, z);
            Material floor = world.getBlockAt(x, y, z).getType();
            Material feet = world.getBlockAt(x, y + 1, z).getType();
            Material head = world.getBlockAt(x, y + 2, z).getType();
            if (!floor.isSolid() || isHazard(floor) || !feet.isAir() && !feet.isPassable()
                    || !head.isAir() && !head.isPassable()) continue;
            npc.getNavigator().setTarget(new Location(world, x + 0.5, y + 1, z + 0.5, origin.getYaw(), origin.getPitch()));
            return;
        }
    }

    private boolean isHazard(Material material) {
        return material == Material.LAVA || material == Material.MAGMA_BLOCK
                || material == Material.FIRE || material == Material.SOUL_FIRE
                || material == Material.CAMPFIRE || material == Material.SOUL_CAMPFIRE;
    }

    @EventHandler public void onNpcDamage(EntityDamageByEntityEvent event) {
        NPC victim = registry.getNPC(event.getEntity());
        if (victim == null || !managed.contains(victim.getId())) return;
        if (!attackable.getOrDefault(victim.getId(), true)) { event.setCancelled(true); return; }
        Entity attacker = event.getDamager();
        NPC attackerNpc = registry.getNPC(attacker);
        if (attackerNpc != null && managed.contains(attackerNpc.getId())) return;
        if (attacker instanceof Player) { /* Players may attack NPCs by default. */ }
    }

    private Entity resolveTarget(String name) {
        Player player = Bukkit.getPlayerExact(name);
        if (player != null) return player;
        NPC npc = findNpc(name);
        return npc != null && npc.isSpawned() ? npc.getEntity() : null;
    }

    private NPC findNpc(String name) {
        for (int id : managed) { NPC npc=registry.getById(id); if(npc!=null && npc.getName().equalsIgnoreCase(name)) return npc; }
        return null;
    }

    private String randomName() {
        String[] first={"Ender","Pixel","Block","Craft","Shadow","Frost","Nova","Lunar","Echo","Storm"};
        String[] second={"Fox","Knight","Miner","Rider","Wolf","Byte","Ninja","Builder","Spark","Ghost"};
        String candidate;
        do { candidate=first[ThreadLocalRandom.current().nextInt(first.length)]+second[ThreadLocalRandom.current().nextInt(second.length)]+ThreadLocalRandom.current().nextInt(10,99); }
        while(findNpc(candidate)!=null);
        return candidate;
    }
    private String randomSkin() { return SKINS[ThreadLocalRandom.current().nextInt(SKINS.length)]; }
    private void copyInventory(PlayerInventory from, PlayerInventory to) {
        to.clear(); to.setContents(cloneItems(from.getStorageContents()));
        to.setArmorContents(cloneItems(from.getArmorContents()));
        to.setItemInOffHand(from.getItemInOffHand() == null ? null : from.getItemInOffHand().clone());
    }
    private ItemStack[] cloneItems(ItemStack[] items) { ItemStack[] copy=new ItemStack[items.length]; for(int i=0;i<items.length;i++) copy[i]=items[i]==null?null:items[i].clone(); return copy; }

    private void help(CommandSender sender) {
        sender.sendMessage(PREFIX + ChatColor.YELLOW + "Befehle:");
        sender.sendMessage("/EndzrNPCS create <Name> | create random <Anzahl>");
        sender.sendMessage("/EndzrNPCS remove <Name|all> | reload");
        sender.sendMessage("/EndzrNPCS target <NPC> <Spieler|NPC|none> | targetall <Spieler|none>");
        sender.sendMessage("/EndzrNPCS attackable <NPC> <all|none> | attackableall <all|none>");
        sender.sendMessage("/EndzrNPCS Kit giveall");
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return filter(List.of("create","remove","target","targetall","attackable","attackableall","kit","reload"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("create")) return filter(List.of("random"), args[1]);
        if (args.length == 2 && List.of("remove","target","attackable").contains(args[0].toLowerCase(Locale.ROOT))) return filter(managed.stream().map(registry::getById).filter(Objects::nonNull).map(NPC::getName).toList(), args[1]);
        if (args.length == 3 && args[0].equalsIgnoreCase("create") && args[1].equalsIgnoreCase("random")) return List.of("5","10","20");
        if (args.length == 3 && args[0].equalsIgnoreCase("attackable")) return filter(List.of("all","none"), args[2]);
        if (args.length == 3 && args[0].equalsIgnoreCase("target")) return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[2]);
        if (args.length == 2 && args[0].equalsIgnoreCase("kit")) return List.of("giveall");
        return List.of();
    }
    private List<String> filter(List<String> values, String prefix) { return values.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))).toList(); }
}