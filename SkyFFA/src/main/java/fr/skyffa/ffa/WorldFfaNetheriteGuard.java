package fr.skyffa.ffa;

import fr.skyffa.SkyFfaPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;

/**
 * World FFA : les objets en netherite ne peuvent pas être récupérés au sol. À la mort, ils
 * disparaissent au lieu de tomber ; on ne peut pas non plus jeter les siens ni ramasser ceux qui traînent.
 * (world-ffa.block-netherite-items: true)
 */
public final class WorldFfaNetheriteGuard implements Listener {

    private final SkyFfaPlugin plugin;

    public WorldFfaNetheriteGuard(SkyFfaPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean active(org.bukkit.World w) {
        return plugin.worldFfa().isWorld(w) && plugin.getConfig().getBoolean("world-ffa.block-netherite-items", true);
    }

    private static boolean netherite(ItemStack it) {
        return it != null && it.getType().name().startsWith("NETHERITE_");
    }

    /** Mort : le stuff en netherite disparaît (il ne tombe pas). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        if (!active(e.getEntity().getWorld())) return;
        e.getDrops().removeIf(WorldFfaNetheriteGuard::netherite);
    }

    /** Tout autre objet en netherite qui apparaîtrait au sol disparaît aussi. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent e) {
        if (active(e.getLocation().getWorld()) && netherite(e.getEntity().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && active(p.getWorld()) && netherite(e.getItem().getItemStack())) {
            e.setCancelled(true);
        }
    }

    /** On garde son armure : impossible de jeter un objet en netherite dans le World FFA. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (active(e.getPlayer().getWorld()) && netherite(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }
}
