package fr.skystaff;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * /perm &lt;joueur&gt; &lt;helper|modo|admin|remove&gt; : donne ou retire un grade (OP et console uniquement).
 * /perm list : liste des grades. /perm info &lt;joueur&gt;.
 */
public final class PermCommand implements CommandExecutor, TabCompleter {

    private final SkyStaffPlugin plugin;

    public PermCommand(SkyStaffPlugin plugin) {
        this.plugin = plugin;
    }

    private static void say(CommandSender s, String mm) {
        s.sendMessage(SkyStaffPlugin.mm(mm));
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] a) {
        if (sender instanceof Player p && !p.isOp()) {
            say(sender, "<red>Seuls les OP peuvent utiliser /perm.");
            return true;
        }
        Roles roles = plugin.roles();
        if (a.length == 0) {
            say(sender, "<yellow>/perm <joueur> <helper|modo|admin|remove> <gray>| <yellow>/perm list <gray>| <yellow>/perm info <joueur>");
            return true;
        }
        if (a[0].equalsIgnoreCase("list")) {
            if (roles.all().isEmpty()) {
                say(sender, "<gray>Aucun grade attribué.");
                return true;
            }
            say(sender, "<gold><bold>Grades :");
            for (Map.Entry<UUID, Roles.Role> en : roles.all().entrySet()) {
                say(sender, "<gray>- <white>" + SkyStaffPlugin.esc(roles.name(en.getKey())) + " <gray>: " + en.getValue().colored());
            }
            return true;
        }
        boolean info = a[0].equalsIgnoreCase("info") && a.length >= 2;
        String name = info ? a[1] : a[0];
        OfflinePlayer t = Bukkit.getPlayerExact(name);
        if (t == null) t = Bukkit.getOfflinePlayerIfCached(name);
        UUID id = t != null ? t.getUniqueId() : roles.findByName(name);   // un joueur déjà gradé reste retrouvable
        if (id == null) {
            say(sender, "<red>Joueur introuvable (il doit s'être déjà connecté) : <white>" + SkyStaffPlugin.esc(name));
            return true;
        }
        if (info) {
            Roles.Role r = roles.get(id);
            say(sender, "<yellow>" + SkyStaffPlugin.esc(name) + " : " + (r == null ? "<gray>aucun grade" : r.colored())
                    + (t != null && t.isOp() ? " <gray>(OP)" : ""));
            return true;
        }
        if (a.length < 2) {
            say(sender, "<yellow>/perm " + SkyStaffPlugin.esc(name) + " <helper|modo|admin|remove>");
            return true;
        }
        String exact = t != null && t.getName() != null ? t.getName() : name;
        if (a[1].equalsIgnoreCase("remove") || a[1].equalsIgnoreCase("clear") || a[1].equalsIgnoreCase("retirer")) {
            if (!roles.remove(id)) {
                say(sender, "<red>" + SkyStaffPlugin.esc(exact) + " n'a pas de grade.");
                return true;
            }
            say(sender, "<green>Grade de <white>" + SkyStaffPlugin.esc(exact) + "</white> retiré.");
            Player on = Bukkit.getPlayer(id);
            if (on != null) on.sendMessage(SkyStaffPlugin.mm("<yellow>Ton grade staff t'a été retiré."));
            return true;
        }
        Roles.Role r = Roles.Role.parse(a[1]);
        if (r == null) {
            say(sender, "<red>Grade inconnu. <gray>Choix : helper, modo, admin, remove");
            return true;
        }
        roles.set(id, exact, r);
        say(sender, "<green><white>" + SkyStaffPlugin.esc(exact) + "</white> est maintenant " + r.colored() + "<green>.");
        Player on = Bukkit.getPlayer(id);
        if (on != null) on.sendMessage(SkyStaffPlugin.mm("<green>Tu es maintenant " + r.colored() + "<green> ! <gray>Fais /staff pour le mode staff."));
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] a) {
        List<String> out = new ArrayList<>();
        if (sender instanceof Player p && !p.isOp()) return out;
        if (a.length == 1) {
            out.addAll(List.of("list", "info"));
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        } else if (a.length == 2 && a[0].equalsIgnoreCase("info")) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        } else if (a.length == 2) {
            out.addAll(List.of("helper", "modo", "admin", "remove"));
        }
        String prefix = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
