package fr.skyhub;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.potion.PotionEffectType;

/** Si le tueur est invisible, son pseudo n'apparaît pas dans le message de mort. */
public final class InvisibleKillListener implements Listener {

    private final SkyHubPlugin plugin;

    public InvisibleKillListener(SkyHubPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        if (!killer.isInvisible() && !killer.hasPotionEffect(PotionEffectType.INVISIBILITY)) return;
        e.deathMessage(plugin.message("invisible-kill", "%player%", victim.getName()));
    }
}
