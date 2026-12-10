package fr.skystaff;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Mode staff : /staff donne un stuff d'objets uniquement et range ton inventaire.
 * <ul>
 *   <li>Ender Pearl : liste des têtes de tous les joueurs (clic = téléportation, clic droit = inventaire) ;</li>
 *   <li>Bâton de Breeze : clique sur le joueur en face de toi pour le freeze / dégeler ;</li>
 *   <li>Papier : clique sur un joueur pour le warn (avec confirmation) ;</li>
 *   <li>Teinture : vanish on / off ;</li>
 *   <li>Barrier : quitte le mode staff, retour à ton stuff et à ta position.</li>
 * </ul>
 * Pendant le mode staff, le joueur porte la marque "skystaff" : SkyHub et SkyFFA ne touchent plus à son inventaire
 * quand il change de monde.
 */
public final class StaffMode implements Listener {

    public static final String META = "skystaff";
    private static final String PEARL = "pearl";
    private static final String FREEZE = "freeze";
    private static final String WARN = "warn";
    private static final String VANISH = "vanish";
    private static final String LEAVE = "leave";

    private record Saved(ItemStack[] contents, int level, float exp, GameMode gm, boolean allowFlight, boolean flying,
                         boolean invulnerable, Location loc) {
    }

    private final SkyStaffPlugin plugin;
    private final NamespacedKey key;
    private final File folder;
    private final Map<UUID, Saved> active = new HashMap<>();
    private final Map<UUID, Long> debounce = new HashMap<>();

    public StaffMode(SkyStaffPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "staff_item");
        this.folder = new File(plugin.getDataFolder(), "saved");
    }

    public boolean isActive(Player p) {
        return active.containsKey(p.getUniqueId());
    }

    // ------------------------------------------------------------------ objets

    private ItemStack item(Material m, String kind, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(SkyStaffPlugin.mm("<!italic>" + name));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(SkyStaffPlugin.mm("<!italic>" + s));
        meta.lore(l);
        meta.addItemFlags(ItemFlag.values());
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, kind);
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack vanishItem(boolean on) {
        return on
                ? item(Material.LIME_DYE, VANISH, "<green><bold>Vanish : ON", "<gray>Les joueurs ne te voient pas.", "", "<yellow>▶ Clic droit pour te montrer")
                : item(Material.GRAY_DYE, VANISH, "<gray><bold>Vanish : OFF", "<gray>Tout le monde te voit.", "", "<yellow>▶ Clic droit pour disparaître");
    }

    private String kind(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    private void giveKit(Player p, boolean vanished) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        Roles r = plugin.roles();
        if (r.can(p, Roles.Action.TP)) inv.setItem(0, item(Material.ENDER_PEARL, PEARL, "<aqua><bold>Joueurs", "<gray>Tous les joueurs du serveur.", "",
                "<yellow>▶ Clic droit : ouvrir la liste"));
        if (r.can(p, Roles.Action.FREEZE)) inv.setItem(1, item(Material.BREEZE_ROD, FREEZE, "<aqua><bold>Freeze", "<gray>Freeze / dégèle le joueur en face de toi.", "",
                "<yellow>▶ Clique sur un joueur"));
        if (r.can(p, Roles.Action.WARN)) inv.setItem(2, item(Material.PAPER, WARN, "<gold><bold>Warn", "<gray>Avertit le joueur en face de toi", "<gray>(avec confirmation).", "",
                "<yellow>▶ Clique sur un joueur"));
        if (r.can(p, Roles.Action.VANISH)) inv.setItem(3, vanishItem(vanished));
        inv.setItem(8, item(Material.BARRIER, LEAVE, "<red><bold>Quitter le mode staff", "<gray>Tu retrouves ton stuff.", "",
                "<yellow>▶ Clic droit"));
        inv.setHeldItemSlot(0);
    }

    // ------------------------------------------------------------------ activer / désactiver

    public void enable(Player p) {
        UUID id = p.getUniqueId();
        if (active.containsKey(id)) return;
        ItemStack[] contents = p.getInventory().getContents();
        ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < copy.length; i++) copy[i] = contents[i] == null ? null : contents[i].clone();
        Saved s = new Saved(copy, p.getLevel(), p.getExp(), p.getGameMode(), p.getAllowFlight(), p.isFlying(),
                p.isInvulnerable(), p.getLocation().clone());
        active.put(id, s);
        writeFile(id, s);

        p.setMetadata(META, new FixedMetadataValue(plugin, true));
        p.setLevel(0);
        p.setExp(0f);
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(true);
        p.setFlying(true);
        p.setInvulnerable(true);
        p.setCollidable(false);
        boolean vanish = plugin.getConfig().getBoolean("auto-vanish", true) && plugin.roles().can(p, Roles.Action.VANISH);
        plugin.moderation().setVanish(p, vanish);
        giveKit(p, vanish);
        p.updateInventory();
        p.sendMessage(SkyStaffPlugin.mm("<green>Mode staff <bold>activé</bold>. <gray>Barrier = quitter."));
    }

    public void disable(Player p) {
        UUID id = p.getUniqueId();
        Saved s = active.remove(id);
        if (s == null) return;
        restore(p, s);
        deleteFile(id);
        p.sendMessage(SkyStaffPlugin.mm("<yellow>Mode staff <bold>désactivé</bold>. <gray>Tu retrouves ton stuff."));
    }

    private void restore(Player p, Saved s) {
        // retour à l'endroit d'origine (les inventaires par monde de SkyHub sont encore suspendus)
        if (s.loc() != null && s.loc().getWorld() != null) p.teleport(s.loc());
        PlayerInventory inv = p.getInventory();
        inv.clear();
        inv.setContents(s.contents());
        p.setLevel(s.level());
        p.setExp(s.exp());
        p.setGameMode(s.gm());
        p.setAllowFlight(s.allowFlight());
        p.setFlying(s.allowFlight() && s.flying());
        p.setInvulnerable(s.invulnerable());
        p.setCollidable(true);
        p.removeMetadata(META, plugin);
        if (plugin.getConfig().getBoolean("auto-vanish", true)) plugin.moderation().setVanish(p, false);
        p.updateInventory();
    }

    /** Arrêt du plugin : tout le monde retrouve son stuff. */
    public void disableAll() {
        for (UUID id : new ArrayList<>(active.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) disable(p);
        }
    }

    // ------------------------------------------------------------------ sauvegarde sur disque (anti-crash)

    private static String enc(ItemStack it) {
        return it == null || it.getType().isAir() ? "" : Base64.getEncoder().encodeToString(it.serializeAsBytes());
    }

    private static ItemStack dec(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(s));
        } catch (Exception e) {
            return null;
        }
    }

    private void writeFile(UUID id, Saved s) {
        YamlConfiguration y = new YamlConfiguration();
        List<String> items = new ArrayList<>();
        for (ItemStack it : s.contents()) items.add(enc(it));
        y.set("items", items);
        y.set("level", s.level());
        y.set("exp", (double) s.exp());
        y.set("gm", s.gm().name());
        y.set("allow-flight", s.allowFlight());
        y.set("flying", s.flying());
        y.set("invulnerable", s.invulnerable());
        if (s.loc() != null && s.loc().getWorld() != null) {
            y.set("loc.world", s.loc().getWorld().getName());
            y.set("loc.x", s.loc().getX());
            y.set("loc.y", s.loc().getY());
            y.set("loc.z", s.loc().getZ());
            y.set("loc.yaw", (double) s.loc().getYaw());
            y.set("loc.pitch", (double) s.loc().getPitch());
        }
        try {
            folder.mkdirs();
            y.save(new File(folder, id + ".yml"));
        } catch (IOException e) {
            plugin.getLogger().warning("Sauvegarde du stuff de " + id + " impossible : " + e.getMessage());
        }
    }

    private void deleteFile(UUID id) {
        File f = new File(folder, id + ".yml");
        if (f.isFile() && !f.delete()) plugin.getLogger().warning("Impossible de supprimer " + f.getName());
    }

    private Saved readFile(UUID id) {
        File f = new File(folder, id + ".yml");
        if (!f.isFile()) return null;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        List<String> l = y.getStringList("items");
        ItemStack[] c = new ItemStack[41];
        for (int i = 0; i < l.size() && i < c.length; i++) c[i] = dec(l.get(i));
        Location loc = null;
        World w = Bukkit.getWorld(y.getString("loc.world", ""));
        if (w != null) {
            loc = new Location(w, y.getDouble("loc.x"), y.getDouble("loc.y"), y.getDouble("loc.z"),
                    (float) y.getDouble("loc.yaw"), (float) y.getDouble("loc.pitch"));
        }
        GameMode gm;
        try {
            gm = GameMode.valueOf(y.getString("gm", "SURVIVAL"));
        } catch (IllegalArgumentException e) {
            gm = GameMode.SURVIVAL;
        }
        return new Saved(c, y.getInt("level"), (float) y.getDouble("exp"), gm, y.getBoolean("allow-flight"),
                y.getBoolean("flying"), y.getBoolean("invulnerable"), loc);
    }

    /** Crash / arrêt brutal pendant le mode staff : à la reconnexion, le stuff est rendu. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (active.containsKey(p.getUniqueId())) return;
        Saved s = readFile(p.getUniqueId());
        if (s == null) return;
        p.setMetadata(META, new FixedMetadataValue(plugin, true));
        restore(p, s);
        deleteFile(p.getUniqueId());
        p.sendMessage(SkyStaffPlugin.mm("<yellow>Ton stuff d'avant le mode staff t'a été rendu."));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        disable(e.getPlayer());
        debounce.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ utilisation des objets

    private boolean slow(Player p) {
        long now = System.currentTimeMillis();
        Long last = debounce.get(p.getUniqueId());
        if (last != null && now - last < 400) return true;
        debounce.put(p.getUniqueId(), now);
        return false;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!isActive(p) || e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a == Action.PHYSICAL) return;
        e.setCancelled(true);
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        String k = kind(e.getItem());
        if (k == null || slow(p)) return;
        switch (k) {
            case PEARL -> {
                if (plugin.roles().can(p, Roles.Action.TP)) plugin.gui().openHeads(p, 0);
            }
            case VANISH -> {
                if (!plugin.roles().can(p, Roles.Action.VANISH)) return;
                boolean on = !plugin.moderation().isVanished(p);
                plugin.moderation().setVanish(p, on);
                p.getInventory().setItemInMainHand(vanishItem(on));
                p.sendMessage(SkyStaffPlugin.mm(on ? "<green>Vanish activé." : "<gray>Vanish désactivé."));
            }
            case LEAVE -> disable(p);
            case FREEZE, WARN -> {
                // clic dans le vide : on vise le joueur en face de toi
                Entity t = p.getTargetEntity(6);
                if (t instanceof Player target) act(p, k, target);
                else p.sendMessage(SkyStaffPlugin.mm("<red>Vise un joueur (6 blocs max)."));
            }
            default -> {
            }
        }
    }

    /** Clic droit directement sur un joueur. */
    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (!isActive(p)) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || !(e.getRightClicked() instanceof Player target)) return;
        String k = kind(p.getInventory().getItemInMainHand());
        if ((FREEZE.equals(k) || WARN.equals(k)) && !slow(p)) act(p, k, target);
    }

    /** Clic gauche (coup) sur un joueur : jamais de dégâts, mais même action. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !isActive(p)) return;
        e.setCancelled(true);
        if (!(e.getEntity() instanceof Player target)) return;
        String k = kind(p.getInventory().getItemInMainHand());
        if ((FREEZE.equals(k) || WARN.equals(k)) && !slow(p)) act(p, k, target);
    }

    private void act(Player staff, String kind, Player target) {
        if (target.equals(staff)) {
            staff.sendMessage(SkyStaffPlugin.mm("<red>Pas sur toi-même."));
            return;
        }
        Roles.Action need = FREEZE.equals(kind) ? Roles.Action.FREEZE : Roles.Action.WARN;
        if (!plugin.roles().can(staff, need)) {
            staff.sendMessage(SkyStaffPlugin.mm("<red>Ton grade ne te permet pas ça."));
            return;
        }
        if (!plugin.roles().canPunish(staff, target)) {
            staff.sendMessage(SkyStaffPlugin.mm("<red>Tu ne peux pas sanctionner ce joueur : son grade est supérieur ou égal au tien."));
            return;
        }
        if (FREEZE.equals(kind)) {
            plugin.moderation().toggleFreeze(target, staff.getName());
        } else {
            plugin.gui().openWarnConfirm(staff, target);
        }
    }

    // ------------------------------------------------------------------ restrictions du mode staff

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (isActive(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isActive(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (isActive(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (isActive(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && isActive(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && isActive(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        if (e.getTarget() instanceof Player p && isActive(p)) e.setCancelled(true);
    }

    /** Les objets du staff ne peuvent pas être déplacés (l'inventaire d'un joueur ouvert avec invsee reste modifiable). */
    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !isActive(p)) return;
        if (e.getClickedInventory() == p.getInventory() || e.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR
                || e.isShiftClick()) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p && isActive(p)) e.setCancelled(true);
    }
}
