package fr.skyhub;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Tab par monde : chaque joueur ne voit dans la liste (tab) que les joueurs de son groupe de mondes
 * (même groupe que les inventaires : world / nether / end ensemble, chaque autre monde à part).
 * Les joueurs ne sont retirés que de la liste : ils restent visibles dans le monde.
 * Permission skyhub.tab.all : voit tout le monde. Désactivable avec tab.per-world: false.
 */
public final class TabVisibility implements Listener {

    private static final String SEE_ALL = "skyhub.tab.all";

    private final SkyHubPlugin plugin;

    public TabVisibility(SkyHubPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        // filet de sécurité : tout est revérifié toutes les 2 s (téléportations, autres plugins...)
        Bukkit.getScheduler().runTaskTimer(plugin, this::refreshAll, 40L, 40L);
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("tab.per-world", true);
    }

    private void apply(Player viewer, Player target) {
        if (viewer.equals(target)) return;
        boolean visible = !enabled() || viewer.hasPermission(SEE_ALL)
                || InventoryManager.group(viewer.getWorld()).equals(InventoryManager.group(target.getWorld()));
        if (visible) viewer.listPlayer(target);
        else viewer.unlistPlayer(target);
    }

    private void refresh(Player p) {
        for (Player o : Bukkit.getOnlinePlayers()) {
            apply(p, o);
            apply(o, p);
        }
    }

    private void refreshAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (Player o : Bukkit.getOnlinePlayers()) apply(p, o);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        refresh(p);
        // l'arrivée au hub (téléportation) change le monde juste après : on revérifie au tick suivant
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) refresh(p);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent e) {
        refresh(e.getPlayer());
    }
}
