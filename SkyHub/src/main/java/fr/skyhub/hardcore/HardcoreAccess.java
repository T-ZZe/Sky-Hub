package fr.skyhub.hardcore;

import fr.skyhub.SkyHubPlugin;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;

/**
 * Fermeture du monde Hardcore : /hardcore close (ou /l close hardcore).
 * Fermé : plus personne ne peut y entrer sauf les OP (et hardcore.admin), et les joueurs
 * qui s'y trouvent sont renvoyés au hub. /hardcore open le rouvre. L'état est sauvegardé
 * dans hardcore-data.yml (il survit aux redémarrages).
 */
public final class HardcoreAccess implements Listener {

    private final SkyHubPlugin plugin;

    public HardcoreAccess(SkyHubPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isClosed() {
        return plugin.data().isClosed();
    }

    /** Un joueur peut entrer dans le Hardcore s'il est ouvert, ou s'il est OP (ou hardcore.admin). */
    public boolean canEnter(Player p) {
        return !isClosed() || p.isOp() || p.hasPermission("hardcore.admin");
    }

    public void close(CommandSender by) {
        if (isClosed()) {
            by.sendMessage(plugin.message("hardcore-already-closed"));
            return;
        }
        plugin.data().setClosed(true);
        plugin.data().save();
        int sent = 0;
        for (World w : Bukkit.getWorlds()) {
            if (!plugin.isHardcoreWorld(w)) continue;
            for (Player p : new ArrayList<>(w.getPlayers())) {
                if (canEnter(p)) continue;
                plugin.hub().sendToHub(p);
                p.sendMessage(plugin.message("hardcore-closing"));
                sent++;
            }
        }
        by.sendMessage(plugin.message("hardcore-closed-ok", "%count%", String.valueOf(sent)));
        plugin.npcManager().refreshCounts();
    }

    public void open(CommandSender by) {
        if (!isClosed()) {
            by.sendMessage(plugin.message("hardcore-already-open"));
            return;
        }
        plugin.data().setClosed(false);
        plugin.data().save();
        by.sendMessage(plugin.message("hardcore-opened-ok"));
        plugin.npcManager().refreshCounts();
    }

    public void status(CommandSender to) {
        to.sendMessage(plugin.message(isClosed() ? "hardcore-status-closed" : "hardcore-status-open"));
    }

    /** Toute autre entrée dans le Hardcore (commande, autre plugin...) est refusée pendant la fermeture. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!isClosed() || e.getTo() == null) return;
        World to = e.getTo().getWorld();
        World from = e.getFrom().getWorld();
        if (!plugin.isHardcoreWorld(to) || plugin.isHardcoreWorld(from)) return;   // overworld <-> nether/end : même monde
        if (canEnter(e.getPlayer())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(plugin.message("hardcore-closed"));
    }
}
