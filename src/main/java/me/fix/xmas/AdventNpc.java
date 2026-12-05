package me.fix.xmas;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Vector;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/** Physical spawn advent attraction. Each player gets a private Santa entity so it can look at them independently. */
final class AdventNpc implements Listener {
    private static final String NPC_TAG = "dillyxmas_santa_npc";
    private static final String DISPLAY_TAG = "dillyxmas_advent_display";
    private final Xmas plugin;
    private final Map<UUID, UUID> ownerByNpc = new HashMap<>();
    private final Map<UUID, ArmorStand> npcByPlayer = new HashMap<>();
    private BukkitTask lookTask;
    private Location anchor;

    AdventNpc(Xmas plugin) {
        this.plugin = plugin;
        loadAnchor();
        removeOldDisplays();
        if (anchor != null) {
            buildCalendarDisplay();
            for (Player p : Bukkit.getOnlinePlayers()) spawnPrivateSanta(p);
            lookTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateLooks, 2L, 2L);
        }
    }

    boolean configured() { return anchor != null; }

    void shutdown() { removeAll(); }

    void setAt(Player admin) {
        removeAll();
        anchor = admin.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
        anchor.setYaw(admin.getLocation().getYaw());
        anchor.setPitch(0);
        plugin.data().set("advent-npc.world", anchor.getWorld().getName());
        plugin.data().set("advent-npc.x", anchor.getX());
        plugin.data().set("advent-npc.y", anchor.getY());
        plugin.data().set("advent-npc.z", anchor.getZ());
        plugin.data().set("advent-npc.yaw", anchor.getYaw());
        plugin.data().set("advent-npc.pitch", 0);
        plugin.saveData();
        buildCalendarDisplay();
        for (Player p : Bukkit.getOnlinePlayers()) spawnPrivateSanta(p);
        if (lookTask != null) lookTask.cancel();
        lookTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateLooks, 2L, 2L);
        plugin.msg(admin, "&aSanta and the physical advent display have been set at this location.");
    }

    void remove(Player admin) {
        removeAll();
        plugin.data().set("advent-npc", null);
        plugin.saveData();
        anchor = null;
        plugin.msg(admin, "&aThe Santa NPC and advent display were removed.");
    }

    private void loadAnchor() {
        String worldName = plugin.data().getString("advent-npc.world");
        if (worldName == null) return;
        var world = Bukkit.getWorld(worldName);
        if (world == null) return;
        anchor = new Location(world,
                plugin.data().getDouble("advent-npc.x"),
                plugin.data().getDouble("advent-npc.y"),
                plugin.data().getDouble("advent-npc.z"),
                (float) plugin.data().getDouble("advent-npc.yaw"), 0);
    }

    private void removeOldDisplays() {
        for (var world : Bukkit.getWorlds()) {
            for (Entity e : world.getEntities()) {
                if (e.getScoreboardTags().contains(NPC_TAG) || e.getScoreboardTags().contains(DISPLAY_TAG)) e.remove();
            }
        }
    }

    private void removeAll() {
        if (lookTask != null) { lookTask.cancel(); lookTask = null; }
        for (ArmorStand stand : new ArrayList<>(npcByPlayer.values())) if (stand.isValid()) stand.remove();
        npcByPlayer.clear(); ownerByNpc.clear();
        removeOldDisplays();
    }

    private void spawnPrivateSanta(Player viewer) {
        if (anchor == null || !viewer.getWorld().equals(anchor.getWorld())) return;
        ArmorStand old = npcByPlayer.remove(viewer.getUniqueId());
        if (old != null && old.isValid()) old.remove();
        ArmorStand stand = anchor.getWorld().spawn(anchor, ArmorStand.class, a -> {
            a.setVisible(true);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setSilent(true);
            a.setCollidable(false);
            a.setCanPickupItems(false);
            a.setArms(true);
            a.setBasePlate(false);
            a.setCustomNameVisible(false);
            a.setPersistent(false);
            a.addScoreboardTag(NPC_TAG);
            a.getEquipment().setHelmet(santaHead());
            a.getEquipment().setChestplate(leather(Material.LEATHER_CHESTPLATE, Color.fromRGB(175, 20, 30)));
            a.getEquipment().setLeggings(leather(Material.LEATHER_LEGGINGS, Color.fromRGB(135, 12, 22)));
            a.getEquipment().setBoots(leather(Material.LEATHER_BOOTS, Color.fromRGB(45, 35, 30)));
            a.getEquipment().setItemInMainHand(new ItemStack(Material.COOKIE));
            a.setHeadPose(new EulerAngle(0, 0, 0));
        });
        for (Player other : Bukkit.getOnlinePlayers()) if (!other.getUniqueId().equals(viewer.getUniqueId())) other.hideEntity(plugin, stand);
        npcByPlayer.put(viewer.getUniqueId(), stand);
        ownerByNpc.put(stand.getUniqueId(), viewer.getUniqueId());
        faceViewer(stand, viewer);
    }

    private ItemStack santaHead() {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        String skinOwner = plugin.getConfig().getString("advent-npc.skin-owner", "SantaClaus");
        if (skinOwner != null && !skinOwner.isBlank()) meta.setOwningPlayer(Bukkit.getOfflinePlayer(skinOwner));
        head.setItemMeta(meta);
        return head;
    }

    private ItemStack leather(Material type, Color color) {
        ItemStack item = new ItemStack(type);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(color);
        item.setItemMeta(meta);
        return item;
    }

    private void updateLooks() {
        if (anchor == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            ArmorStand stand = npcByPlayer.get(p.getUniqueId());
            if (!p.getWorld().equals(anchor.getWorld())) {
                if (stand != null) { stand.remove(); npcByPlayer.remove(p.getUniqueId()); ownerByNpc.remove(stand.getUniqueId()); }
                continue;
            }
            if (stand == null || !stand.isValid()) spawnPrivateSanta(p);
            else faceViewer(stand, p);
        }
    }

    private void faceViewer(ArmorStand stand, Player viewer) {
        Location eye = viewer.getEyeLocation();
        Location head = anchor.clone().add(0, 1.55, 0);
        Vector toward = eye.toVector().subtract(head.toVector());
        if (toward.lengthSquared() < 0.001) return;
        Location direction = head.clone().setDirection(toward);
        stand.setRotation(direction.getYaw(), 0);
        double pitch = Math.toRadians(-direction.getPitch());
        stand.setHeadPose(new EulerAngle(pitch, 0, 0));
    }

    private void buildCalendarDisplay() {
        if (anchor == null) return;
        Location forward = anchor.getDirection().setY(0).normalize();
        if (forward.lengthSquared() < 0.01) forward = new Vector(0, 0, 1);
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Location center = anchor.clone().subtract(forward.clone().multiply(3.2)).add(0, 2.2, 0);
        spawnText(center.clone().add(0, 2.5, 0), "&c&lDILLY SMP &6&lADVENT CALENDAR", 1.5f);
        spawnText(center.clone().add(0, 2.12, 0), "&fRight-click Santa to open your gifts!", 0.85f);
        // A decorative framed 5 x 5 calendar made of physical item displays and floating day numbers.
        for (int day = 1; day <= 25; day++) {
            final int dayNumber = day;
            int row = (dayNumber - 1) / 5;
            int col = (dayNumber - 1) % 5;
            Location cell = center.clone().add(right.clone().multiply((col - 2) * 0.82)).add(0, (2 - row) * 0.82, 0);
            cell.getWorld().spawn(cell, ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(((dayNumber + row) % 4 == 0) ? Material.GREEN_SHULKER_BOX : Material.RED_SHULKER_BOX));
                d.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                d.setRotation(anchor.getYaw(), 0);
                d.setPersistent(false);
                d.addScoreboardTag(DISPLAY_TAG);
            });
            TextDisplay number = cell.getWorld().spawn(cell.clone().add(forward.clone().multiply(0.28)), TextDisplay.class, t -> {
                t.text(Component.text(String.format("%02d", dayNumber)).color(net.kyori.adventure.text.format.NamedTextColor.GOLD).decorate(net.kyori.adventure.text.format.TextDecoration.BOLD));
                t.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                t.setAlignment(TextDisplay.TextAlignment.CENTER);
                t.setSeeThrough(true);
                t.setShadowed(true);
                t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                t.setPersistent(false);
                t.addScoreboardTag(DISPLAY_TAG);
            });
        }
        // Festive top trim and side decorations.
        for (int i = -2; i <= 2; i++) {
            Location trim = center.clone().add(right.clone().multiply(i * 0.82)).add(0, 2.45, 0);
            spawnItem(trim, Material.GLOW_BERRIES);
        }
        spawnItem(center.clone().add(right.clone().multiply(-2.65)).add(0, 0, 0), Material.LANTERN);
        spawnItem(center.clone().add(right.clone().multiply(2.65)), Material.LANTERN);
        spawnText(anchor.clone().add(0, 2.65, 0), "&e&l✦ &c&lSANTA &e&l✦", 1.2f);
        spawnText(anchor.clone().add(0, 2.35, 0), "&b&l/advent", 0.95f);
    }

    private void spawnText(Location at, String legacy, float width) {
        at.getWorld().spawn(at, TextDisplay.class, t -> {
            t.text(Xmas.c(legacy));
            t.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setSeeThrough(true);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            t.setLineWidth((int) (width * 100));
            t.setPersistent(false);
            t.addScoreboardTag(DISPLAY_TAG);
        });
    }

    private void spawnItem(Location at, Material material) {
        at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(new ItemStack(material));
            d.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
            d.setPersistent(false);
            d.addScoreboardTag(DISPLAY_TAG);
        });
    }

    @EventHandler
    public void onNpcClick(PlayerInteractAtEntityEvent event) {
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof ArmorStand stand)) return;
        UUID owner = ownerByNpc.get(stand.getUniqueId());
        if (owner == null || !owner.equals(event.getPlayer().getUniqueId())) return;
        event.setCancelled(true);
        plugin.advent().open(event.getPlayer());
        event.getPlayer().playSound(event.getPlayer().getLocation(), org.bukkit.Sound.BLOCK_CHEST_OPEN, 0.8f, 1.2f);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity().getScoreboardTags().contains(NPC_TAG) || event.getEntity().getScoreboardTags().contains(DISPLAY_TAG)) event.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (anchor == null) return;
        Player joining = event.getPlayer();
        for (ArmorStand existing : npcByPlayer.values()) joining.hideEntity(plugin, existing);
        Bukkit.getScheduler().runTaskLater(plugin, () -> spawnPrivateSanta(joining), 2L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ArmorStand stand = npcByPlayer.remove(event.getPlayer().getUniqueId());
        if (stand != null) { ownerByNpc.remove(stand.getUniqueId()); stand.remove(); }
    }
}
