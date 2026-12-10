package fr.skyhub.jump;

import fr.skyhub.SkyHubPlugin;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * /jump dall                              : te donne la plaque de pression en or (plaque jump)
 * /jump dall modif start                  : départ du jump = là où tu es
 * /jump dall modif blocks [bloc1..bloc5]  : pattern de blocs (5 max ; sans argument : les blocs de ta barre rapide)
 * /jump record                            : pose le classement (top 15) là où tu es ; /jump record remove le retire
 */
public final class JumpCommand implements CommandExecutor, TabCompleter {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final SkyHubPlugin plugin;
    private final JumpModule jump;

    public JumpCommand(SkyHubPlugin plugin, JumpModule jump) {
        this.plugin = plugin;
        this.jump = jump;
    }

    private static boolean is(String arg, String... names) {
        for (String n : names) if (arg.equalsIgnoreCase(n)) return true;
        return false;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("skyhub.admin")) {
            sender.sendMessage(plugin.message("no-permission"));
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(plugin.message("players-only"));
            return true;
        }
        if (args.length == 0) {
            p.sendMessage(plugin.message("jump-usage"));
            return true;
        }

        if (is(args[0], "dall", "dal", "plaque", "plate")) {
            if (args.length == 1) {
                p.getInventory().addItem(jump.plateItem());
                p.sendMessage(plugin.message("jump-plate-given"));
            } else if (is(args[1], "modif", "modi", "modifier", "edit")) {
                modify(p, args);
            } else {
                p.sendMessage(plugin.message("jump-usage"));
            }
            return true;
        }
        if (is(args[0], "record", "recor", "classement", "top")) {
            if (args.length >= 2 && is(args[1], "remove", "delete", "supprimer")) {
                p.sendMessage(plugin.message(jump.removeBoard() ? "jump-board-removed" : "jump-board-none"));
            } else {
                jump.setBoard(p.getLocation().add(0, 2.5, 0));
                p.sendMessage(plugin.message("jump-board-set"));
            }
            return true;
        }
        p.sendMessage(plugin.message("jump-usage"));
        return true;
    }

    private void modify(Player p, String[] args) {
        String what = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "";
        if (is(what, "start", "depart", "départ")) {
            Location l = p.getLocation();
            jump.setStart(l);
            p.sendMessage(plugin.message("jump-start-set"));
        } else if (is(what, "blocks", "blocs", "pattern")) {
            Set<Material> mats = new LinkedHashSet<>();
            if (args.length >= 4) {
                for (int i = 3; i < args.length; i++) {
                    Material m = Material.matchMaterial(args[i]);
                    if (m == null || !JumpModule.validBlock(m)) {
                        p.sendMessage(plugin.message("jump-bad-block", "%block%", args[i]));
                        return;
                    }
                    mats.add(m);
                }
            } else {
                for (int i = 0; i < 9; i++) {
                    ItemStack it = p.getInventory().getItem(i);
                    if (it != null && JumpModule.validBlock(it.getType())) mats.add(it.getType());
                }
            }
            if (mats.isEmpty()) {
                p.sendMessage(plugin.message("jump-no-blocks"));
                return;
            }
            if (mats.size() > 5) {
                p.sendMessage(plugin.message("jump-too-many"));
                return;
            }
            jump.setPattern(new ArrayList<>(mats));
            List<String> names = new ArrayList<>();
            for (Material m : mats) names.add(m.name().toLowerCase(Locale.ROOT));
            p.sendMessage(plugin.message("jump-pattern-set", "%blocks%", String.join(", ", names)));
        } else {
            List<String> cur = new ArrayList<>();
            for (Material m : jump.pattern()) cur.add(m.name().toLowerCase(Locale.ROOT));
            Location st = jump.startLocation();
            p.sendMessage(MM.deserialize("<yellow>/jump dall modif start <gray>- départ du jump = ta position"));
            p.sendMessage(MM.deserialize("<yellow>/jump dall modif blocks [bloc1 ... bloc5] <gray>- pattern (sans argument : ta barre rapide)"));
            p.sendMessage(MM.deserialize("<gray>Départ : <white>" + (st == null ? "non défini"
                    : st.getWorld().getName() + " " + st.getBlockX() + " " + st.getBlockY() + " " + st.getBlockZ())
                    + "<gray> | Pattern : <white>" + String.join(", ", cur)));
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("skyhub.admin")) return out;
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            for (String s : List.of("dall", "record")) if (s.startsWith(last)) out.add(s);
        } else if (args.length == 2 && is(args[0], "dall", "dal", "plaque", "plate")) {
            if ("modif".startsWith(last)) out.add("modif");
        } else if (args.length == 2 && is(args[0], "record", "recor", "classement", "top")) {
            if ("remove".startsWith(last)) out.add("remove");
        } else if (args.length == 3 && is(args[0], "dall", "dal", "plaque", "plate")) {
            for (String s : List.of("start", "blocks")) if (s.startsWith(last)) out.add(s);
        } else if (args.length >= 4 && is(args[0], "dall", "dal", "plaque", "plate")
                && is(args[2], "blocks", "blocs", "pattern")) {
            out.addAll(JumpModule.blockNames(last));
        }
        return out;
    }
}
