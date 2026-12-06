package fr.skyffa.ffa;

import fr.skyffa.SkyFfaPlugin;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * World FFA : un vrai monde (relief normal) avec une bordure carrée.
 * <ul>
 *   <li>on apparaît à un endroit aléatoire dans la zone ;</li>
 *   <li>la zone fait {@code base-size} blocs de côté (250), +{@code size-step} (250) tous les
 *       {@code players-per-step} (5) joueurs présents dans le monde ;</li>
 *   <li>toutes les {@code zone-change-minutes} (90 = 1h30) la zone change : nouveau centre ailleurs
 *       dans le monde, et tous les joueurs sont téléportés à un endroit aléatoire de la nouvelle zone.</li>
 * </ul>
 * Pendant la vie d'une zone la bordure ne rétrécit jamais (même si des joueurs partent) ;
 * sa taille est recalculée au changement de zone.
 */
public final class WorldFfa implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final SkyFfaPlugin plugin;
    private final Set<Integer> warned = new HashSet<>();
    private World world;
    private BossBar bar;
    private double size;
    private long nextChange;

    public WorldFfa(SkyFfaPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ config

    private boolean cfgEnabled() {
        return plugin.getConfig().getBoolean("world-ffa.enabled", true);
    }

    private String worldName() {
        return plugin.getConfig().getString("world-ffa.world", "worldffa");
    }

    private int base() {
        return Math.max(10, plugin.getConfig().getInt("world-ffa.base-size", 250));
    }

    private int step() {
        return Math.max(0, plugin.getConfig().getInt("world-ffa.size-step", 250));
    }

    private int perStep() {
        return Math.max(1, plugin.getConfig().getInt("world-ffa.players-per-step", 5));
    }

    private long intervalMs() {
        return Math.max(1, plugin.getConfig().getLong("world-ffa.zone-change-minutes", 90)) * 60_000L;
    }

    private GameMode gamemode() {
        try {
            return GameMode.valueOf(plugin.getConfig().getString("world-ffa.gamemode", "SURVIVAL").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return GameMode.SURVIVAL;
        }
    }

    /** Côté de la zone pour n joueurs : 250 de base, +250 tous les 5 joueurs. */
    private double sizeFor(int players) {
        return base() + (double) step() * (players / perStep());
    }

    // ------------------------------------------------------------------ état

    /** Vrai si le monde World FFA est actif. */
    public boolean enabled() {
        return world != null;
    }

    public boolean isWorld(World w) {
        return w != null && world != null && w.getUID().equals(world.getUID());
    }

    public int playersIn() {
        return world == null ? 0 : world.getPlayers().size();
    }

    public int sizeNow() {
        return (int) Math.round(size);
    }

    public long secondsLeft() {
        return Math.max(0, (nextChange - System.currentTimeMillis() + 999) / 1000);
    }

    public String info() {
        if (world == null) return "<red>World FFA désactivé ou monde introuvable.";
        Location c = world.getWorldBorder().getCenter();
        return "<green>World FFA : <white>" + playersIn() + "</white> joueur(s), zone <white>" + sizeNow() + "x" + sizeNow()
                + "</white> centrée en <white>" + c.getBlockX() + " " + c.getBlockZ()
                + "</white>, prochain changement dans <white>" + fmt(secondsLeft());
    }

    // ------------------------------------------------------------------ démarrage

    public void start() {
        if (!cfgEnabled()) return;
        String name = worldName();
        World w = Bukkit.getWorld(name);
        if (w == null) {
            try {
                w = new WorldCreator(name).environment(World.Environment.NORMAL).createWorld();
            } catch (Exception e) {
                plugin.getLogger().warning("Impossible de créer le monde World FFA (" + name + ") : " + e.getMessage());
                return;
            }
        }
        if (w == null) return;
        world = w;
        world.setPVP(true);
        bar = BossBar.bossBar(MM.deserialize("<green>World FFA"), 1f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);

        // bordure provisoire, puis un vrai centre en terre ferme
        size = sizeFor(0);
        WorldBorder b = world.getWorldBorder();
        b.setCenter(0, 0);
        b.setSize(size);
        pickCenter(null, 12, center -> {
            b.setCenter(center.getX(), center.getZ());
            plugin.getLogger().info("World FFA : zone " + sizeNow() + "x" + sizeNow() + " en "
                    + center.getBlockX() + " " + center.getBlockZ());
        });
        nextChange = System.currentTimeMillis() + intervalMs();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    // ------------------------------------------------------------------ boucle (1 s)

    private void tick() {
        if (world == null) return;
        List<Player> inside = world.getPlayers();

        // la bordure grandit quand il y a plus de joueurs (jamais l'inverse pendant une zone)
        double target = sizeFor(inside.size());
        if (target > size) grow(target, inside);

        long left = secondsLeft();
        if (left <= 0) {
            changeZone();
            left = secondsLeft();
        } else {
            Integer fire = null;
            for (int w : plugin.getConfig().getIntegerList("world-ffa.warnings")) {
                if (left <= w && warned.add(w) && (fire == null || w < fire)) fire = w;
            }
            if (fire != null) {
                for (Player p : inside) p.sendMessage(plugin.message("worldffa-warn", "%time%", fmt(left)));
            }
        }

        // barre de boss : taille de la zone + temps avant le changement
        bar.name(MM.deserialize("<green><bold>World FFA</bold> <gray>| Zone <white>" + sizeNow() + "x" + sizeNow()
                + " <gray>| Changement dans <white>" + fmt(left)));
        bar.progress((float) Math.max(0, Math.min(1, left * 1000.0 / intervalMs())));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isWorld(p.getWorld())) p.showBossBar(bar);
            else p.hideBossBar(bar);
        }
    }

    private void grow(double target, List<Player> inside) {
        size = target;
        world.getWorldBorder().setSize(target, Math.max(0, plugin.getConfig().getLong("world-ffa.growth-seconds", 10)));
        for (Player p : inside) p.sendMessage(plugin.message("worldffa-grow", "%size%", String.valueOf(sizeNow())));
    }

    /** Nouvelle zone : nouveau centre, bordure recalculée, tous les joueurs repartent au hasard dedans. */
    public void changeZone() {
        if (world == null) return;
        nextChange = System.currentTimeMillis() + intervalMs();
        warned.clear();
        WorldBorder b = world.getWorldBorder();
        Location old = b.getCenter();
        pickCenter(old, 20, center -> {
            size = sizeFor(world.getPlayers().size());
            b.setCenter(center.getX(), center.getZ());
            b.setSize(size);
            plugin.getLogger().info("World FFA : nouvelle zone " + sizeNow() + "x" + sizeNow() + " en "
                    + center.getBlockX() + " " + center.getBlockZ());
            for (Player p : new ArrayList<>(world.getPlayers())) {
                p.sendMessage(plugin.message("worldffa-change", "%size%", String.valueOf(sizeNow())));
                findSpot(8, spot -> {
                    if (!p.isOnline() || !isWorld(p.getWorld())) return;
                    p.teleportAsync(spot).thenAccept(ok -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (p.isOnline()) p.setFallDistance(0);
                    }));
                });
            }
        });
    }

    // ------------------------------------------------------------------ rejoindre

    public void join(Player p) {
        FfaCombat combat = plugin.ffaCombat();
        if (combat.isInCombat(p) && !combat.bypass(p)) {
            p.closeInventory();
            p.sendMessage(plugin.message("ffa-in-combat", "%seconds%", String.valueOf(combat.remaining(p))));
            return;
        }
        p.closeInventory();
        if (world == null) {
            p.sendMessage(plugin.message("world-closed", "%name%", "World FFA"));
            return;
        }
        if (isWorld(p.getWorld())) {
            p.sendMessage(plugin.message("worldffa-already"));
            return;
        }
        p.sendMessage(plugin.message("worldffa-join"));
        findSpot(8, spot -> {
            if (!p.isOnline()) return;
            p.teleportAsync(spot).thenAccept(ok -> {
                if (!ok) return;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) return;
                    p.setGameMode(gamemode());
                    p.setFallDistance(0);
                });
                // kit de départ si l'inventaire de ce monde est vide (le changement d'inventaire de SkyHub est déjà fait)
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (p.isOnline() && isWorld(p.getWorld()) && p.getInventory().isEmpty()) plugin.worldKit().tryGive(p);
                }, 3L);
            });
        });
    }

    /** Mort dans le World FFA : on réapparaît à un endroit aléatoire de la zone. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        if (!isWorld(e.getPlayer().getWorld())) return;
        e.setRespawnLocation(randomSpotNow());
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && isWorld(p.getWorld())) plugin.worldKit().tryGive(p);
        }, 3L);
    }

    // ------------------------------------------------------------------ endroits aléatoires

    /** Cherche (chunk chargé en asynchrone) un point sûr dans la zone, puis appelle done sur le thread principal. */
    private void findSpot(int attempts, Consumer<Location> done) {
        WorldBorder b = world.getWorldBorder();
        double half = Math.max(1, b.getSize() / 2 - 4);
        Location c = b.getCenter();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int x = (int) Math.floor(c.getX() + r.nextDouble(-half, half));
        int z = (int) Math.floor(c.getZ() + r.nextDouble(-half, half));
        world.getChunkAtAsync(x >> 4, z >> 4).whenComplete((chunk, err) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Location spot = err == null ? surface(x, z) : null;
                    if (spot != null || attempts <= 0) done.accept(spot != null ? spot : fallback(c));
                    else findSpot(attempts - 1, done);
                }));
    }

    /** Version immédiate (charge les chunks tout de suite) : réapparition après une mort. */
    private Location randomSpotNow() {
        WorldBorder b = world.getWorldBorder();
        double half = Math.max(1, b.getSize() / 2 - 4);
        Location c = b.getCenter();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            Location s = surface((int) Math.floor(c.getX() + r.nextDouble(-half, half)),
                    (int) Math.floor(c.getZ() + r.nextDouble(-half, half)));
            if (s != null) return s;
        }
        return fallback(c);
    }

    /** Cherche un centre de zone en terre ferme (pas d'océan), au moins min-move blocs de l'ancien. */
    private void pickCenter(Location avoid, int attempts, Consumer<Location> done) {
        int max = Math.max(500, plugin.getConfig().getInt("world-ffa.max-center", 10000));
        double minMove = plugin.getConfig().getDouble("world-ffa.min-move", 1500);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int x = r.nextInt(-max, max + 1);
        int z = r.nextInt(-max, max + 1);
        if (avoid != null && attempts > 0 && Math.hypot(x - avoid.getX(), z - avoid.getZ()) < minMove) {
            pickCenter(avoid, attempts - 1, done);
            return;
        }
        world.getChunkAtAsync(x >> 4, z >> 4).whenComplete((chunk, err) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Location land = err == null ? surface(x, z) : null;
                    if (land != null || attempts <= 0) done.accept(land != null ? land : new Location(world, x + 0.5, 64, z + 0.5));
                    else pickCenter(avoid, attempts - 1, done);
                }));
    }

    /** Point sûr au sol en (x, z) ou null (eau, lave, cactus, plafond...). Le chunk doit être chargé. */
    private Location surface(int x, int z) {
        int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Block ground = world.getBlockAt(x, y, z);
        if (ground.isLiquid() || unsafeGround(ground.getType())) return null;
        if (!world.getBlockAt(x, y + 1, z).isPassable() || !world.getBlockAt(x, y + 2, z).isPassable()) return null;
        return new Location(world, x + 0.5, y + 1, z + 0.5,
                (float) ThreadLocalRandom.current().nextDouble(-180, 180), 0f);
    }

    private Location fallback(Location center) {
        int x = center.getBlockX();
        int z = center.getBlockZ();
        int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return new Location(world, x + 0.5, y + 1, z + 0.5);
    }

    private static boolean unsafeGround(Material m) {
        return switch (m) {
            case CACTUS, MAGMA_BLOCK, FIRE, SOUL_FIRE, CAMPFIRE, SOUL_CAMPFIRE, SWEET_BERRY_BUSH,
                 POWDER_SNOW, WITHER_ROSE, CAVE_AIR, VOID_AIR, AIR -> true;
            default -> false;
        };
    }

    private static String fmt(long s) {
        if (s >= 3600) return (s / 3600) + " h " + String.format("%02d", (s % 3600) / 60) + " min";
        if (s >= 60) return (s / 60) + " min " + String.format("%02d", s % 60) + " s";
        return s + " s";
    }
}
