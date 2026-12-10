package fr.skyhub.hardcore;

import fr.skyhub.SkyHubPlugin;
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

/**
 * /bounty                  : joueurs connectés (clic sur une tête : voir / définir la prime)
 * /bounty list             : primes en cours
 * /bounty remove &lt;pseudo&gt;  : (poseur de primes ou admin) retire une prime et récupère les objets
 * /bounty setter &lt;pseudo|clear&gt; : (admin) désigne LA personne qui peut poser des primes
 */
public final class BountyCommand implements CommandExecutor, TabCompleter {

    private final SkyHubPlugin plugin;
    private final BountyManager bounty;

    public BountyCommand(SkyHubPlugin plugin, BountyManager bounty) {
        this.plugin = plugin;
        this.bounty = bounty;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("hardcore.admin");

        switch (sub) {
            case "" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(plugin.message("players-only"));
                    return true;
                }
                bounty.openList(p);
            }
            case "list" -> {
                List<String> all = bounty.describeAll();
                if (all.isEmpty()) {
                    sender.sendMessage(plugin.message("bounty-list-empty"));
                    return true;
                }
                sender.sendMessage(plugin.message("bounty-list-title"));
                for (String line : all) {
                    String[] p = line.split("\\|", 2);
                    sender.sendMessage(plugin.message("bounty-list-line", "%player%", p[0], "%count%", p[1]));
                }
            }
            case "setter" -> {
                if (!admin) {
                    sender.sendMessage(plugin.message("no-permission"));
                    return true;
                }
                if (args.length < 2) {
                    String cur = bounty.setterName();
                    sender.sendMessage(plugin.message(cur.isEmpty() ? "bounty-setter-none" : "bounty-setter-is", "%player%", cur));
                } else if (args[1].equalsIgnoreCase("clear")) {
                    bounty.clearSetter();
                    sender.sendMessage(plugin.message("bounty-setter-cleared"));
                } else {
                    OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                    bounty.setSetter(target);
                    sender.sendMessage(plugin.message("bounty-setter-set", "%player%", args[1]));
                }
            }
            case "remove" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(plugin.message("players-only"));
                    return true;
                }
                if (!admin && !bounty.isSetter(p)) {
                    sender.sendMessage(plugin.message("bounty-not-allowed"));
                    return true;
                }
                if (args.length < 2) {
                    p.sendMessage(plugin.message("bounty-usage"));
                    return true;
                }
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
                p.sendMessage(plugin.message(bounty.removeTo(target, p) ? "bounty-removed" : "bounty-none",
                        "%player%", args[1]));
            }
            default -> sender.sendMessage(plugin.message("bounty-usage"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            for (String s : List.of("list", "remove", "setter")) if (s.startsWith(last)) out.add(s);
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("setter") || args[0].equalsIgnoreCase("remove"))) {
            if (args[0].equalsIgnoreCase("setter") && "clear".startsWith(last)) out.add("clear");
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(last)) out.add(p.getName());
            }
        }
        return out;
    }
}
