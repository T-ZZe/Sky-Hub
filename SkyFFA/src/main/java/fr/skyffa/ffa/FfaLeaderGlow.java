package fr.skyffa.ffa;

import fr.skyffa.SkyFfaPlugin;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dans chaque zone FFA (et le World FFA), le joueur avec le plus de kills depuis sa dernière mort
 * brille en doré (glowing, visible à travers les murs). Il perd l'effet à sa mort, s'il est dépassé,
 * ou s'il quitte la zone. Réglages : ffa.leader-glow (true), ffa.leader-glow-min-kills (1).
 */
public final class FfaLeaderGlow implements Listener {

    private static final String TEAM = "ffa_leader";

    private final SkyFfaPlugin plugin;
    /** kills depuis la dernière mort. */
    private final Map<UUID, Integer> lifeKills = new HashMap<>();
    /** zone -> joueur en doré. */
    private final Map<String, UUID> leaders = new HashMap<>();
    private final Set<UUID> glowing = new HashSet<>();

    public FfaLeaderGlow(SkyFfaPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 40L, 40L);
    }

    public void stop() {
        for (UUID id : new HashSet<>(glowing)) unglow(id);
        leaders.clear();
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("ffa.leader-glow", true);
    }

    private Team team() {
        var sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team t = sb.getTeam(TEAM);
        if (t == null) t = sb.registerNewTeam(TEAM);
        t.color(NamedTextColor.GOLD);
        return t;
    }

    /** Zone du joueur : uhc, mace... (zone FFA), "worldffa", ou null. */
    private String arena(Player p) {
        if (plugin.worldFfa().isWorld(p.getWorld())) return "worldffa";
        if (!plugin.ffa().isFfa(p.getWorld())) return null;
        FfaMode m = plugin.kits().getMode(p.getUniqueId());
        return m == null ? null : m.key;
    }

    private void glow(Player p) {
        glowing.add(p.getUniqueId());
        team().addEntry(p.getName());
        p.setGlowing(true);
    }

    private void unglow(UUID id) {
        glowing.remove(id);
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            team().removeEntry(p.getName());
            p.setGlowing(false);
        }
    }

    /** Recalcule le meilleur de chaque zone (en cas d'égalité, le joueur déjà en doré le reste). */
    private void refresh() {
        if (!enabled()) {
            if (!glowing.isEmpty()) stop();
            return;
        }
        int min = Math.max(1, plugin.getConfig().getInt("ffa.leader-glow-min-kills", 1));
        Map<String, Player> best = new HashMap<>();
        Map<String, Integer> bestN = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            String a = arena(p);
            if (a == null) {
                lifeKills.remove(p.getUniqueId());   // la série ne suit pas hors du FFA
                continue;
            }
            int n = lifeKills.getOrDefault(p.getUniqueId(), 0);
            if (n < min || p.isDead()) continue;
            Player cur = best.get(a);
            boolean incumbent = p.getUniqueId().equals(leaders.get(a));
            if (cur == null || n > bestN.get(a) || (n == bestN.get(a) && incumbent)) {
                best.put(a, p);
                bestN.put(a, n);
            }
        }
        Set<UUID> keep = new HashSet<>();
        for (Map.Entry<String, Player> en : best.entrySet()) {
            Player p = en.getValue();
            keep.add(p.getUniqueId());
            if (!p.getUniqueId().equals(leaders.get(en.getKey()))) {
                glow(p);
                for (Player o : p.getWorld().getPlayers()) {
                    if (en.getKey().equals(arena(o))) {
                        o.sendMessage(plugin.message("ffa-leader-new", "%player%", p.getName(),
                                "%kills%", String.valueOf(bestN.get(en.getKey()))));
                    }
                }
            }
        }
        for (UUID id : new HashSet<>(glowing)) if (!keep.contains(id)) unglow(id);
        leaders.clear();
        for (Map.Entry<String, Player> en : best.entrySet()) leaders.put(en.getKey(), en.getValue().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        String a = arena(victim);
        if (a == null) return;
        lifeKills.remove(victim.getUniqueId());
        unglow(victim.getUniqueId());
        Player killer = victim.getKiller();
        if (killer != null && !killer.equals(victim) && a.equals(arena(killer))) {
            lifeKills.merge(killer.getUniqueId(), 1, Integer::sum);
        }
        Bukkit.getScheduler().runTask(plugin, this::refresh);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        lifeKills.remove(id);
        if (glowing.contains(id)) unglow(id);
    }

    /** Sécurité : un joueur resté en doré après un crash redevient normal. */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (team().hasEntry(p.getName()) && !glowing.contains(p.getUniqueId())) {
            team().removeEntry(p.getName());
            p.setGlowing(false);
        }
    }
}
