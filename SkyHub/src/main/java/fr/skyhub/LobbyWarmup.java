package fr.skyhub;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * /lobby (/hub, /l) dans le monde Hardcore : interdit en combat, sinon compte à rebours de
 * {@code hardcore.lobby-delay-seconds} secondes (5 par défaut) sans bouger (seule la caméra est libre).
 * Bouger, être frappé ou entrer en combat annule le retour au hub.
 * Les autres mondes gardent un /lobby instantané (le FFA a son propre délai dans SkyFFA).
 */
public final class LobbyWarmup implements Listener {

    private final SkyHubPlugin plugin;
    private final HubWorld hub;
    private final Map<UUID, Pending> pending = new HashMap<>();

    public LobbyWarmup(SkyHubPlugin plugin, HubWorld hub) {
        this.plugin = plugin;
        this.hub = hub;
    }

    /** En combat dans le monde Hardcore (les joueurs avec enchantlimit.bypass ne sont jamais en combat). */
    public boolean inHardcoreCombat(Player p) {
        if (p.hasPermission("enchantlimit.bypass")) return false;
        var menu = plugin.menu();
        var combat = menu == null ? null : menu.combat();
        return combat != null && combat.isInCombat(p);
    }

    /** Lance le retour au hub depuis le monde Hardcore (délai + interdit en combat). */
    public void lobbyFromHardcore(Player p) {
        if (inHardcoreCombat(p)) {
            p.sendMessage(plugin.message("hardcore-lobby-combat"));
            return;
        }
        int delay = Math.max(0, plugin.getConfig().getInt("hardcore.lobby-delay-seconds", 5));
        if (delay == 0 || p.hasPermission("enchantlimit.bypass")) {
            goHub(p);
            return;
        }
        if (pending.containsKey(p.getUniqueId())) {
            p.sendMessage(plugin.message("lobby-already"));
            return;
        }
        Pending pd = new Pending(p, delay);
        pending.put(p.getUniqueId(), pd);
        p.sendMessage(plugin.message("lobby-start", "%seconds%", String.valueOf(delay)));
        p.sendActionBar(plugin.message("lobby-bar", "%seconds%", String.valueOf(delay)));
        pd.runTaskTimer(plugin, 20L, 20L);
    }

    private void goHub(Player p) {
        hub.sendToHub(p);
        p.sendMessage(plugin.message("hub-teleport"));
    }

    private final class Pending extends BukkitRunnable {
        private final Player player;
        private int left;

        Pending(Player player, int left) {
            this.player = player;
            this.left = left;
        }

        @Override
        public void run() {
            if (!player.isOnline() || player.isDead()) {
                stop(player);
                return;
            }
            if (inHardcoreCombat(player)) {
                LobbyWarmup.this.cancel(player, "lobby-cancelled-combat");
                return;
            }
            left--;
            if (left <= 0) {
                stop(player);
                goHub(player);
            } else {
                player.sendActionBar(plugin.message("lobby-bar", "%seconds%", String.valueOf(left)));
            }
        }
    }

    private void cancel(Player p, String messageKey) {
        if (stop(p) && p.isOnline()) p.sendMessage(plugin.message(messageKey));
    }

    private boolean stop(Player p) {
        Pending pd = pending.remove(p.getUniqueId());
        if (pd == null) return false;
        pd.cancel();
        return true;
    }

    // ------------------------------------------------------------ événements

    /** Seule la caméra peut bouger : tout changement de position annule le retour au hub. */
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (pending.isEmpty() || !pending.containsKey(e.getPlayer().getUniqueId())) return;
        Location to = e.getTo();
        if (to == null) return;
        Location from = e.getFrom();
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            cancel(e.getPlayer(), "lobby-cancelled-move");
        }
    }

    /** Être frappé annule tout de suite (le combat tag, lui, est vérifié chaque seconde). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (pending.isEmpty()) return;
        if (e.getEntity() instanceof Player p && pending.containsKey(p.getUniqueId())) {
            cancel(p, "lobby-cancelled-combat");
        }
        if (e.getDamager() instanceof Player d && pending.containsKey(d.getUniqueId())) {
            cancel(d, "lobby-cancelled-combat");
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        stop(e.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        stop(e.getPlayer());
    }
}
