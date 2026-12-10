package fr.skystaff;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Freeze, vanish, mute et ban (application des sanctions). */
public final class Moderation implements Listener {

    private final SkyStaffPlugin plugin;
    private final File file;
    private final Set<UUID> frozen = new HashSet<>();
    private final Set<UUID> vanished = new HashSet<>();

    public Moderation(SkyStaffPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "frozen.yml");
        for (String s : YamlConfiguration.loadConfiguration(file).getStringList("frozen")) {
            try {
                frozen.add(UUID.fromString(s));
            } catch (IllegalArgumentException ignored) {
                // ligne invalide
            }
        }
    }

    public void start() {
        // rappel toutes les 3 s aux joueurs freeze
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (UUID id : frozen) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    p.sendActionBar(SkyStaffPlugin.mm("<red><bold>❄ Tu es freeze</bold> <gray>- ne te déconnecte pas, un modérateur arrive."));
                }
            }
        }, 60L, 60L);
    }

    public void stop() {
        for (Player v : Bukkit.getOnlinePlayers()) {
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (!v.equals(o)) v.showPlayer(plugin, o);
            }
        }
    }

    private void saveFrozen() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("frozen", frozen.stream().map(UUID::toString).toList());
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible d'écrire frozen.yml : " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ freeze

    public boolean isFrozen(Player p) {
        return frozen.contains(p.getUniqueId());
    }

    /** Freeze / dégèle. Renvoie true si le joueur est maintenant freeze. */
    public boolean toggleFreeze(Player target, String by) {
        UUID id = target.getUniqueId();
        boolean now = frozen.add(id);
        if (!now) frozen.remove(id);
        saveFrozen();
        if (now) {
            target.sendMessage(SkyStaffPlugin.mm("<red><bold>❄ Tu as été freeze par le staff.</bold> <gray>Ne te déconnecte pas et réponds au modérateur."));
            target.sendTitle("§c§l❄ FREEZE", "§7Ne te déconnecte pas", 5, 60, 10);
        } else {
            target.sendMessage(SkyStaffPlugin.mm("<green>Tu n'es plus freeze."));
        }
        plugin.notifyStaff("<yellow>" + SkyStaffPlugin.esc(by) + "</yellow> a " + (now ? "<red>freeze" : "<green>dégelé")
                + "</yellow> <white>" + SkyStaffPlugin.esc(target.getName()));
        return now;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!frozen.contains(e.getPlayer().getUniqueId()) || e.getTo() == null) return;
        Location f = e.getFrom();
        Location t = e.getTo();
        if (f.getX() == t.getX() && f.getY() == t.getY() && f.getZ() == t.getZ()) return;   // la caméra reste libre
        Location back = f.clone();
        back.setYaw(t.getYaw());
        back.setPitch(t.getPitch());
        e.setTo(back);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (isFrozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isFrozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (isFrozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (isFrozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && isFrozen(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!isFrozen(e.getPlayer())) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(SkyStaffPlugin.mm("<red>Tu ne peux pas utiliser de commande tant que tu es freeze."));
    }

    // ------------------------------------------------------------------ vanish

    public boolean isVanished(Player p) {
        return vanished.contains(p.getUniqueId());
    }

    public void setVanish(Player p, boolean on) {
        if (on) vanished.add(p.getUniqueId());
        else vanished.remove(p.getUniqueId());
        refreshVanish();
    }

    private boolean canSee(Player viewer) {
        return plugin.roles().isStaff(viewer) || viewer.hasPermission("skystaff.see");
    }

    /** Les joueurs en vanish sont cachés à tous ceux qui ne sont pas du staff. */
    public void refreshVanish() {
        for (Player v : Bukkit.getOnlinePlayers()) {
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (v.equals(o)) continue;
                if (vanished.contains(o.getUniqueId()) && !canSee(v)) v.hidePlayer(plugin, o);
                else v.showPlayer(plugin, o);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (isFrozen(p)) {
            plugin.notifyStaff("<red>" + SkyStaffPlugin.esc(p.getName()) + "</red> s'est reconnecté <red>freeze</red>.");
        }
        Bukkit.getScheduler().runTask(plugin, this::refreshVanish);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (isVanished(p)) e.quitMessage(null);   // pas de message de départ en vanish
        if (isFrozen(p)) {
            plugin.notifyStaff("<red><bold>" + SkyStaffPlugin.esc(p.getName()) + "</bold> s'est déconnecté en étant freeze !");
        }
    }

    // ------------------------------------------------------------------ mute / ban

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Sanctions.Entry m = plugin.sanctions().mute(e.getPlayer().getUniqueId());
        if (m == null) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(SkyStaffPlugin.mm("<red>Tu es muet (" + Sanctions.format(m.until()) + ") : <white>"
                + SkyStaffPlugin.esc(m.reason())));
    }

    @EventHandler
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        Sanctions.Entry b = plugin.sanctions().ban(e.getUniqueId());
        if (b == null) return;
        e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, banScreen(b));
    }

    public static Component banScreen(Sanctions.Entry b) {
        return SkyStaffPlugin.mm("<red><bold>Tu es banni.</bold>\n\n<gray>Raison : <white>" + SkyStaffPlugin.esc(b.reason())
                + "\n<gray>Durée restante : <white>" + Sanctions.format(b.until()));
    }

    /** Pseudos utiles pour l'auto-complétion. */
    public List<String> frozenNames() {
        return frozen.stream().map(u -> {
            Player p = Bukkit.getPlayer(u);
            return p == null ? null : p.getName();
        }).filter(java.util.Objects::nonNull).toList();
    }
}
