package fr.skystaff;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.Locale;
import java.util.Set;

/**
 * Seuls les vrais OP (et la console) peuvent utiliser /op et /deop. Les grades Helper / Modérateur / Admin
 * ne donnent jamais le droit de se mettre OP, même si un plugin de permissions leur accorde tout (*).
 * Le mode créatif est aussi réservé aux OP : /gamemode creative, /gm c, un autre plugin... tout est refusé.
 */
public final class OpGuard implements Listener {

    private static final Set<String> BLOCKED = Set.of("op", "deop");

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (p.isOp()) return;
        String msg = e.getMessage();
        if (msg.length() < 2) return;
        String label = msg.substring(1).trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');            // minecraft:op, bukkit:op
        if (colon >= 0) label = label.substring(colon + 1);
        if (!BLOCKED.contains(label)) return;
        e.setCancelled(true);
        p.sendMessage(SkyStaffPlugin.mm("<red>Seuls les OP peuvent utiliser /" + label + "."));
    }

    /** Créatif interdit à tout joueur non-OP (y compris les grades du staff), quelle que soit la méthode. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onGameMode(PlayerGameModeChangeEvent e) {
        Player p = e.getPlayer();
        if (p.isOp() || e.getNewGameMode() != GameMode.CREATIVE) return;
        e.setCancelled(true);
        p.sendMessage(SkyStaffPlugin.mm("<red>Le mode créatif est réservé aux OP."));
    }

    /** Un joueur qui n'est plus OP et qui était resté en créatif repasse en survie. */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!p.isOp() && p.getGameMode() == GameMode.CREATIVE) p.setGameMode(GameMode.SURVIVAL);
    }
}
