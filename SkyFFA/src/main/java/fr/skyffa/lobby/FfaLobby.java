package fr.skyffa.lobby;

import fr.skyffa.SkyFfaPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lobby du FFA : un monde vide avec une plateforme. On y arrive en cliquant sur le mob FFA du hub
 * (et avec /lobby depuis une zone FFA ou le World FFA).
 * <ul>
 *   <li>inventaire : une <b>boussole</b> (choisir le mode : UHC, Mace, Crystal, Cart PvP, Pot, World FFA)
 *       et une <b>teinture</b> : verte = tu vois les joueurs du lobby, grise = tu ne vois que toi ;</li>
 *   <li>l'inventaire du lobby est séparé de celui des zones par SkyHub : rien ne revient des zones PvP ;</li>
 *   <li>pas de dégâts, pas de faim, pas de construction ; chute dans le vide = retour sur la plateforme.</li>
 * </ul>
 */
public final class FfaLobby implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String COMPASS = "compass";
    private static final String DYE = "dye";
    private static final String STAFF = "skyhub.admin";

    private final SkyFfaPlugin plugin;
    private final NamespacedKey itemKey;
    /** Joueurs qui ont choisi de ne voir personne (teinture grise). */
    private final Set<UUID> hidden = new HashSet<>();
    private final Map<UUID, Long> toggleCooldown = new HashMap<>();
    private World world;

    public FfaLobby(SkyFfaPlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "lobby_item");
    }

    // ------------------------------------------------------------------ config

    private String worldName() {
        return plugin.getConfig().getString("ffa-lobby.world", "ffalobby");
    }

    private int platformY() {
        return plugin.getConfig().getInt("ffa-lobby.platform-y", 100);
    }

    private int radius() {
        return Math.max(3, plugin.getConfig().getInt("ffa-lobby.platform-radius", 9));
    }

    private int compassSlot() {
        return Math.max(0, Math.min(8, plugin.getConfig().getInt("ffa-lobby.compass-slot", 0)));
    }

    private int dyeSlot() {
        return Math.max(0, Math.min(8, plugin.getConfig().getInt("ffa-lobby.dye-slot", 8)));
    }

    private GameMode gamemode() {
        try {
            return GameMode.valueOf(plugin.getConfig().getString("ffa-lobby.gamemode", "ADVENTURE").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return GameMode.ADVENTURE;
        }
    }

    private Material material(String path, Material def) {
        Material m = Material.matchMaterial(plugin.getConfig().getString(path, def.name()));
        return m != null && m.isBlock() ? m : def;
    }

    /** Les inventaires séparés par monde (SkyHub) sont indispensables : sinon on ne vide jamais l'inventaire. */
    private boolean separateInventories() {
        Plugin hub = Bukkit.getPluginManager().getPlugin("SkyHub");
        if (hub == null) return true;   // pas de SkyHub : rien à vérifier
        return hub.getConfig().getBoolean("inventories.separate", true);
    }

    // ------------------------------------------------------------------ monde

    public void start() {
        if (!plugin.getConfig().getBoolean("ffa-lobby.enabled", true)) return;
        String name = worldName();
        World w = Bukkit.getWorld(name);
        if (w == null) {
            try {
                w = new WorldCreator(name)
                        .environment(World.Environment.NORMAL)
                        .generator(new LobbyVoidGenerator(platformY() + 1))
                        .generateStructures(false)
                        .createWorld();
            } catch (Exception e) {
                plugin.getLogger().warning("Impossible de créer le lobby FFA (" + name + ") : " + e.getMessage());
                return;
            }
        }
        if (w == null) return;
        world = w;
        world.setPVP(false);
        buildPlatform();
        world.setSpawnLocation(spawn());
        if (!separateInventories()) {
            plugin.getLogger().warning("SkyHub : inventories.separate est à false. Le lobby FFA est désactivé "
                    + "(il viderait l'inventaire des joueurs). Remets inventories.separate: true.");
        }
        // jour permanent, temps clair
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (world == null) return;
            world.setTime(6000);
            world.setStorm(false);
            world.setThundering(false);
        }, 20L, 100L);
    }

    public void stop() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (!viewer.equals(o)) viewer.showPlayer(plugin, o);
            }
        }
        hidden.clear();
    }

    /** Le lobby est utilisable : monde créé et inventaires séparés. */
    public boolean enabled() {
        return world != null && separateInventories();
    }

    public World world() {
        return world;
    }

    public boolean isLobby(World w) {
        return w != null && world != null && w.getUID().equals(world.getUID());
    }

    public Location spawn() {
        return new Location(world, 0.5, platformY() + 1, 0.5, 180f, 0f);
    }

    private void buildPlatform() {
        int y = platformY();
        if (!world.getBlockAt(0, y, 0).getType().isAir()) return;   // déjà construite
        plugin.getLogger().info("Construction de la plateforme du lobby FFA...");
        int r = radius();
        Material floor = material("ffa-lobby.floor-material", Material.SMOOTH_QUARTZ);
        Material border = material("ffa-lobby.border-material", Material.GOLD_BLOCK);
        Material center = material("ffa-lobby.center-material", Material.SEA_LANTERN);
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > r + 0.3) continue;
                Material m = d >= r - 1.0 ? border : floor;
                if (x == 0 && z == 0) m = center;
                world.getBlockAt(x, y, z).setType(m, false);
            }
        }
    }

    // ------------------------------------------------------------------ entrer dans le lobby

    /** Téléporte le joueur sur la plateforme (le kit boussole + teinture est posé à l'arrivée). */
    public void enter(Player p) {
        if (!enabled()) {
            plugin.ffa().openMenu(p);
            return;
        }
        p.closeInventory();
        if (isLobby(p.getWorld())) {
            prepare(p);
            return;
        }
        p.sendMessage(plugin.message("lobby-enter"));
        p.teleportAsync(spawn());   // l'arrivée est gérée par onWorldChange (inventaire, objets, mode de jeu)
    }

    private static boolean bypass(Player p) {
        return p.getGameMode() == GameMode.CREATIVE && p.hasPermission(STAFF);
    }

    /** Inventaire du lobby : uniquement la boussole et la teinture. */
    private void prepare(Player p) {
        if (!p.isOnline() || !isLobby(p.getWorld()) || bypass(p) || p.hasMetadata("skystaff")) return;
        PlayerInventory inv = p.getInventory();
        inv.clear();
        inv.setItem(compassSlot(), compass());
        inv.setItem(dyeSlot(), dye(!hidden.contains(p.getUniqueId())));
        inv.setHeldItemSlot(compassSlot());
        p.setGameMode(gamemode());
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(max != null ? max.getValue() : 20.0);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        for (PotionEffect fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
        p.updateInventory();
        refreshVisibility();
    }

    // ------------------------------------------------------------------ objets

    private static Component c(String s) {
        return MM.deserialize("<!italic>" + s);
    }

    private ItemStack tagged(Material m, String kind, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        meta.lore(java.util.Arrays.stream(lore).map(FfaLobby::c).toList());
        meta.addItemFlags(ItemFlag.values());
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, kind);
        it.setItemMeta(meta);
        return it;
    }

    public ItemStack compass() {
        return tagged(Material.COMPASS, COMPASS, "<gold><bold>Choisir un mode",
                "<gray>UHC, Mace, Crystal, Cart PvP, Pot", "<gray>ou World FFA.", "", "<yellow>▶ Clic droit");
    }

    public ItemStack dye(boolean visible) {
        return visible
                ? tagged(Material.LIME_DYE, DYE, "<green><bold>Joueurs : visibles",
                        "<gray>Tu vois les joueurs du lobby.", "", "<yellow>▶ Clic droit pour les cacher")
                : tagged(Material.GRAY_DYE, DYE, "<gray><bold>Joueurs : cachés",
                        "<gray>Tu ne vois que toi.", "", "<yellow>▶ Clic droit pour les afficher");
    }

    private String kind(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
    }

    // ------------------------------------------------------------------ visibilité des joueurs

    /** Teinture grise = on ne voit que soi dans le lobby ; verte = tout le monde. */
    public void refreshVisibility() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            boolean hideMode = hidden.contains(viewer.getUniqueId()) && isLobby(viewer.getWorld());
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (viewer.equals(o)) continue;
                if (hideMode && isLobby(o.getWorld())) viewer.hidePlayer(plugin, o);
                else viewer.showPlayer(plugin, o);
            }
        }
    }

    private void toggleVisibility(Player p) {
        long now = System.currentTimeMillis();
        Long last = toggleCooldown.get(p.getUniqueId());
        if (last != null && now - last < 600) return;
        toggleCooldown.put(p.getUniqueId(), now);

        boolean nowHidden = hidden.add(p.getUniqueId());
        if (!nowHidden) hidden.remove(p.getUniqueId());
        PlayerInventory inv = p.getInventory();
        ItemStack[] all = inv.getContents();
        for (int i = 0; i < all.length; i++) {
            if (DYE.equals(kind(all[i]))) inv.setItem(i, dye(!nowHidden));
        }
        p.sendMessage(plugin.message(nowHidden ? "lobby-hidden" : "lobby-visible"));
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, nowHidden ? 0.8f : 1.2f);
        refreshVisibility();
    }

    // ------------------------------------------------------------------ événements

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!isLobby(p.getWorld())) return;
        String k = kind(e.getItem());
        if (k == null) return;
        e.setCancelled(true);
        if (COMPASS.equals(k)) plugin.ffa().openMenu(p);
        else if (DYE.equals(k)) toggleVisibility(p);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (isLobby(p.getWorld())) {
            // SkyHub range / charge l'inventaire du monde au même moment : on attend 3 ticks
            Bukkit.getScheduler().runTaskLater(plugin, () -> prepare(p), 3L);
        } else {
            Bukkit.getScheduler().runTask(plugin, this::refreshVisibility);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTask(plugin, this::refreshVisibility);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        hidden.remove(e.getPlayer().getUniqueId());
        toggleCooldown.remove(e.getPlayer().getUniqueId());
    }

    // ---- protection du lobby

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (isLobby(e.getBlock().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isLobby(e.getBlock().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (isLobby(e.getPlayer().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (isLobby(e.getPlayer().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && isLobby(p.getWorld()) && !bypass(p)) e.setCancelled(true);
    }

    /** On ne peut pas déplacer la boussole ni la teinture dans l'inventaire. */
    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !isLobby(p.getWorld()) || bypass(p)) return;
        e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !isLobby(p.getWorld()) || bypass(p)) return;
        e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && isLobby(p.getWorld())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && isLobby(p.getWorld())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!isLobby(e.getLocation().getWorld())) return;
        if (e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onWeather(WeatherChangeEvent e) {
        if (isLobby(e.getWorld()) && e.toWeatherState()) e.setCancelled(true);
    }

    /** Chute dans le vide : retour sur la plateforme. */
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo();
        if (to == null || !isLobby(to.getWorld())) return;
        if (to.getY() < platformY() - 8) {
            Player p = e.getPlayer();
            p.setFallDistance(0);
            p.teleportAsync(spawn());
        }
    }

    /** Pour les autres classes : liste des commandes autorisées dans le lobby. */
    public List<String> allowedCommands() {
        return plugin.getConfig().getStringList("ffa.allowed-commands");
    }
}
