package fr.skyhub.event;

import fr.skyhub.SkyHubPlugin;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;

/**
 * Fermeture du monde Event : /event close, /l close event (idem Hardcore).
 * Fermé : plus personne ne peut y entrer sauf les OP (et skyhub.admin) ; les joueurs qui s'y
 * trouvent sont renvoyés au hub. /event open ou /l open event le rouvre.
 * L'état est sauvegardé dans event.yml (il survit aux redémarrages).
 */
public final class EventAccess implements Listener {

    private final SkyHubPlugin plugin;

    public EventAccess(SkyHubPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isClosed() {
        return plugin.event() != null && plugin.event().isClosed();
    }

    /** Un joueur peut entrer dans l'Event s'il est ouvert, ou s'il est OP (ou skyhub.admin). */
    public boolean canEnter(Player p) {
        return !isClosed() || p.isOp() || p.hasPermission("skyhub.admin");
    }

    public void close(CommandSender by) {
        EventModule ev = plugin.event();
        if (ev == null) {
            by.sendMessage(plugin.message("world-closed", "%name%", plugin.npcManager().displayName("event")));
            return;
        }
        if (ev.isClosed()) {
            by.sendMessage(plugin.message("event-already-closed"));
            return;
        }
        ev.setClosed(true);
        int sent = 0;
        if (ev.world() != null) {
            for (Player p : new ArrayList<>(ev.world().getPlayers())) {
                if (canEnter(p)) continue;
                plugin.hub().sendToHub(p);
                p.sendMessage(plugin.message("event-closing"));
                sent++;
            }
        }
        by.sendMessage(plugin.message("event-closed-ok", "%count%", String.valueOf(sent)));
        plugin.npcManager().refreshCounts();
    }

    public void open(CommandSender by) {
        EventModule ev = plugin.event();
        if (ev == null || !ev.isClosed()) {
            by.sendMessage(plugin.message("event-already-open"));
            return;
        }
        ev.setClosed(false);
        by.sendMessage(plugin.message("event-opened-ok"));
        plugin.npcManager().refreshCounts();
    }

    public void status(CommandSender to) {
        to.sendMessage(plugin.message(isClosed() ? "event-status-closed" : "event-status-open"));
    }

    /** Toute autre entrée dans l'Event (commande, autre plugin...) est refusée pendant la fermeture. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!isClosed() || e.getTo() == null) return;
        if (!plugin.isEventWorld(e.getTo().getWorld()) || plugin.isEventWorld(e.getFrom().getWorld())) return;
        if (canEnter(e.getPlayer())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(plugin.message("event-closed"));
    }
}
