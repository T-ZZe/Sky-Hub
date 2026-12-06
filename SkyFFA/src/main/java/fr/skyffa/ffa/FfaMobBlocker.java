package fr.skyffa.ffa;

import fr.skyffa.SkyFfaPlugin;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;

/**
 * Aucun mob n'apparaît dans le FFA (zones : ffa.block-mob-spawns) ni dans le World FFA
 * (world-ffa.block-mob-spawns). Les apparitions demandées par un admin (œuf, /summon) et par
 * les plugins (raison CUSTOM) restent possibles.
 */
public final class FfaMobBlocker implements Listener {

    private final SkyFfaPlugin plugin;

    public FfaMobBlocker(SkyFfaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        World w = e.getLocation().getWorld();
        boolean blocked = (plugin.ffa().isFfa(w) && plugin.getConfig().getBoolean("ffa.block-mob-spawns", true))
                || (plugin.worldFfa().isWorld(w) && plugin.getConfig().getBoolean("world-ffa.block-mob-spawns", true));
        if (!blocked) return;
        switch (e.getSpawnReason()) {
            case CUSTOM, COMMAND, SPAWNER_EGG -> {
                // apparitions volontaires : autorisées
            }
            default -> e.setCancelled(true);
        }
    }
}
