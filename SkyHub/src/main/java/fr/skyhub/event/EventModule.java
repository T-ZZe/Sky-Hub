package fr.skyhub.event;

import fr.skyhub.SkyHubPlugin;
import fr.skyhub.VoidGenerator;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Monde « Event » : un monde totalement vide.
 * <ul>
 *   <li>/event set spawn : point d'arrivée ;</li>
 *   <li>/event set checkpoint &lt;nom&gt; / /event delete checkpoint &lt;nom&gt; : checkpoints nommés ;</li>
 *   <li>un checkpoint est validé quand on passe à côté ; on revient au dernier validé (sinon au spawn)
 *       après une mort ou une chute dans le vide.</li>
 * </ul>
 * Données dans plugins/SkyHub/event.yml.
 */
public final class EventModule implements Listener {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_\\-]{1,32}");

    private final SkyHubPlugin plugin;
    private final File file;
    private YamlConfiguration data;
    private World world;
    /** nom en minuscules -> checkpoint (le nom d'origine est gardé pour l'affichage). */
    private final Map<String, Checkpoint> checkpoints = new LinkedHashMap<>();
    /** joueur -> dernier checkpoint validé (clé en minuscules). */
    private final Map<UUID, String> reached = new HashMap<>();

    private record Checkpoint(String name, Location loc) {
    }

    public EventModule(SkyHubPlugin plugin) {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "event.yml");
    }

    // ------------------------------------------------------------------ démarrage

    public String worldName() {
        return plugin.getConfig().getString("npcs.event.world", "Event");
    }

    /** Crée / charge le monde vide Event. Retourne false si impossible. */
    public boolean enable() {
        data = YamlConfiguration.loadConfiguration(file);
        String name = worldName();
        World w = Bukkit.getWorld(name);
        if (w == null) {
            try {
                w = new WorldCreator(name)
                        .environment(World.Environment.NORMAL)
                        .generator(new VoidGenerator())
                        .generateStructures(false)
                        .createWorld();
            } catch (Exception e) {
                plugin.getLogger().warning("Impossible de créer le monde Event (" + name + ") : " + e.getMessage());
                return false;
            }
        }
        if (w == null) return false;
        world = w;

        // Mondes vides : pas de plateforme tant qu'un spawn n'est pas défini, sauf petite plateforme de sécurité
        if (!data.contains("spawn.x") && plugin.getConfig().getBoolean("event.default-platform", true)) {
            buildDefaultPlatform();
        }
        world.setSpawnLocation(spawn());
        loadData();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info("Monde Event prêt : " + name + " (" + checkpoints.size() + " checkpoint(s)).");
        return true;
    }

    private void buildDefaultPlatform() {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (world.getBlockAt(x, 64, z).getType().isAir()) {
                    world.getBlockAt(x, 64, z).setType(Material.STONE, false);
                }
            }
        }
    }

    private void loadData() {
        checkpoints.clear();
        ConfigurationSection cps = data.getConfigurationSection("checkpoints");
        if (cps != null) {
            for (String n : cps.getKeys(false)) {
                ConfigurationSection s = cps.getConfigurationSection(n);
                if (s != null) checkpoints.put(n.toLowerCase(Locale.ROOT), new Checkpoint(n, read(s)));
            }
        }
        reached.clear();
        ConfigurationSection pr = data.getConfigurationSection("progress");
        if (pr != null) {
            for (String id : pr.getKeys(false)) {
                try {
                    reached.put(UUID.fromString(id), pr.getString(id, "").toLowerCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    // identifiant invalide : ignoré
                }
            }
        }
    }

    private Location read(ConfigurationSection s) {
        return new Location(world, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
    }

    private void write(String path, Location l) {
        data.set(path + ".x", l.getX());
        data.set(path + ".y", l.getY());
        data.set(path + ".z", l.getZ());
        data.set(path + ".yaw", (double) l.getYaw());
        data.set(path + ".pitch", (double) l.getPitch());
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible d'écrire event.yml : " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ API

    public World world() {
        return world;
    }

    public boolean isEventWorld(World w) {
        return w != null && world != null && w.getUID().equals(world.getUID());
    }

    public boolean validName(String n) {
        return NAME.matcher(n).matches();
    }

    /** Monde Event fermé : seuls les OP peuvent y entrer (sauvegardé dans event.yml). */
    public boolean isClosed() {
        return data != null && data.getBoolean("closed", false);
    }

    public void setClosed(boolean closed) {
        data.set("closed", closed ? true : null);
        save();
    }

    public Location spawn() {
        if (data.contains("spawn.x")) return read(data.getConfigurationSection("spawn"));
        return new Location(world, 0.5, 65, 0.5, 0f, 0f);
    }

    public void setSpawn(Location l) {
        write("spawn", l);
        save();
        world.setSpawnLocation(l);
    }

    /** Retourne true si le checkpoint existait déjà (il est alors déplacé). */
    public boolean setCheckpoint(String name, Location l) {
        String key = name.toLowerCase(Locale.ROOT);
        Checkpoint old = checkpoints.get(key);
        String shown = old != null ? old.name() : name;
        if (old != null) data.set("checkpoints." + old.name(), null);
        write("checkpoints." + shown, l);
        save();
        checkpoints.put(key, new Checkpoint(shown, l.clone()));
        return old != null;
    }

    public boolean deleteCheckpoint(String name) {
        Checkpoint old = checkpoints.remove(name.toLowerCase(Locale.ROOT));
        if (old == null) return false;
        data.set("checkpoints." + old.name(), null);
        save();
        return true;
    }

    public List<String> checkpointNames() {
        List<String> out = new ArrayList<>();
        for (Checkpoint c : checkpoints.values()) out.add(c.name());
        return out;
    }

    public Location checkpoint(String name) {
        Checkpoint c = checkpoints.get(name.toLowerCase(Locale.ROOT));
        return c == null ? null : c.loc().clone();
    }

    /** Dernier checkpoint validé par le joueur, sinon le spawn. */
    public Location respawnPoint(Player p) {
        String key = reached.get(p.getUniqueId());
        Checkpoint c = key == null ? null : checkpoints.get(key);
        return c != null ? c.loc().clone() : spawn();
    }

    /** Entrée par le mob du hub : spawn (ou dernier checkpoint), mode de jeu du mob. */
    public void enter(Player p) {
        if (world == null) {
            p.sendMessage(plugin.message("world-closed", "%name%", plugin.npcManager().displayName("event")));
            return;
        }
        GameMode gm;
        try {
            gm = GameMode.valueOf(plugin.getConfig().getString("npcs.event.gamemode", "ADVENTURE").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            gm = GameMode.ADVENTURE;
        }
        final GameMode gamemode = gm;
        p.teleportAsync(respawnPoint(p)).thenAccept(ok -> {
            if (!ok) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) return;
                p.setGameMode(gamemode);
                p.setFallDistance(0);
            });
        });
    }

    // ------------------------------------------------------------------ événements

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo();
        if (to == null || !isEventWorld(to.getWorld())) return;
        Location from = e.getFrom();
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) return;
        Player p = e.getPlayer();

        // chute dans le vide : retour au dernier checkpoint sans mourir
        if (plugin.getConfig().getBoolean("event.void-rescue", true) && to.getY() < world.getMinHeight() - 10) {
            p.setFallDistance(0);
            p.teleportAsync(respawnPoint(p));
            return;
        }

        double r = plugin.getConfig().getDouble("event.checkpoint-radius", 2.0);
        if (r <= 0) return;
        double r2 = r * r;
        String current = reached.get(p.getUniqueId());
        for (Map.Entry<String, Checkpoint> en : checkpoints.entrySet()) {
            if (en.getKey().equals(current)) continue;
            if (en.getValue().loc().distanceSquared(to) <= r2) {
                reached.put(p.getUniqueId(), en.getKey());
                data.set("progress." + p.getUniqueId(), en.getKey());
                save();
                p.sendActionBar(plugin.message("event-checkpoint-reached", "%name%", en.getValue().name()));
                break;
            }
        }
    }

    /** Mort dans l'Event : retour au dernier checkpoint (sinon au spawn). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        if (!isEventWorld(e.getPlayer().getWorld())) return;
        e.setRespawnLocation(respawnPoint(e.getPlayer()));
    }
}
