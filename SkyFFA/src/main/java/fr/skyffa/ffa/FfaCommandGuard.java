package fr.skyffa.ffa;

import fr.skyffa.SkyFfaPlugin;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.List;
import java.util.Locale;

/**
 * Dans le lobby FFA, les zones FFA et le World FFA, un joueur ne peut taper que les commandes de
 * {@code ffa.allowed-commands} (kit, spawn, lobby, hub, l). {@code world} (shop) est ajouté dans le
 * World FFA. Les admins (skyhub.admin) peuvent tout taper.
 */
public final class FfaCommandGuard implements Listener {

    private static final String STAFF = "skyhub.admin";

    private final SkyFfaPlugin plugin;

    public FfaCommandGuard(SkyFfaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        World w = p.getWorld();
        boolean worldFfa = plugin.worldFfa().isWorld(w);
        boolean area = worldFfa || plugin.ffa().isFfa(w) || plugin.lobby().isLobby(w);
        if (!area || p.hasPermission(STAFF)) return;
        if (!plugin.getConfig().getBoolean("ffa.restrict-commands", true)) return;

        String msg = e.getMessage();
        if (msg.length() < 2) return;
        String raw = msg.substring(1).trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        int colon = raw.indexOf(':');             // skyffa:kit
        final String label = colon >= 0 ? raw.substring(colon + 1) : raw;

        List<String> allowed = plugin.getConfig().getStringList("ffa.allowed-commands");
        if (allowed.stream().anyMatch(a -> a.equalsIgnoreCase("/" + label) || a.equalsIgnoreCase(label))) return;
        if (worldFfa && label.equals("world")) return;

        e.setCancelled(true);
        p.sendMessage(plugin.message("ffa-command-blocked"));
    }
}
