package fr.skyhub.event;

import fr.skyhub.SkyHubPlugin;
import org.bukkit.Location;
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
 * /event set spawn                    : spawn de l'Event (là où tu es)
 * /event set checkpoint &lt;nom&gt;    : crée / déplace un checkpoint
 * /event delete checkpoint &lt;nom&gt; : supprime un checkpoint
 * /event list                         : liste les checkpoints
 * /event tp [spawn|nom]               : te téléporte au spawn ou à un checkpoint
 */
public final class EventCommand implements CommandExecutor, TabCompleter {

    private final SkyHubPlugin plugin;
    private final EventModule event;

    public EventCommand(SkyHubPlugin plugin, EventModule event) {
        this.plugin = plugin;
        this.event = event;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("skyhub.admin")) {
            sender.sendMessage(plugin.message("no-permission"));
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("list")) {
            List<String> names = event.checkpointNames();
            sender.sendMessage(names.isEmpty() ? plugin.message("event-checkpoint-none")
                    : plugin.message("event-checkpoint-list", "%list%", String.join(", ", names)));
            return true;
        }
        // fermeture du monde Event (utilisable depuis la console)
        if (sub.equals("close") || sub.equals("open") || sub.equals("status")) {
            if (plugin.eventAccess() == null) {
                sender.sendMessage(plugin.message("event-usage"));
                return true;
            }
            switch (sub) {
                case "close" -> plugin.eventAccess().close(sender);
                case "open" -> plugin.eventAccess().open(sender);
                default -> plugin.eventAccess().status(sender);
            }
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(plugin.message("players-only"));
            return true;
        }

        switch (sub) {
            case "set" -> {
                String what = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "";
                if (what.equals("spawn")) {
                    if (!inEvent(p)) return true;
                    event.setSpawn(p.getLocation());
                    p.sendMessage(plugin.message("event-spawn-set"));
                } else if (what.equals("checkpoint") && args.length >= 3) {
                    if (!inEvent(p)) return true;
                    if (!event.validName(args[2])) {
                        p.sendMessage(plugin.message("event-bad-name"));
                        return true;
                    }
                    boolean moved = event.setCheckpoint(args[2], p.getLocation());
                    p.sendMessage(plugin.message(moved ? "event-checkpoint-moved" : "event-checkpoint-set", "%name%", args[2]));
                } else {
                    p.sendMessage(plugin.message("event-usage"));
                }
            }
            case "delete", "remove" -> {
                if (args.length >= 3 && args[1].equalsIgnoreCase("checkpoint")) {
                    p.sendMessage(plugin.message(event.deleteCheckpoint(args[2]) ? "event-checkpoint-deleted"
                            : "event-checkpoint-unknown", "%name%", args[2]));
                } else {
                    p.sendMessage(plugin.message("event-usage"));
                }
            }
            case "tp" -> {
                Location dest;
                if (args.length < 2 || args[1].equalsIgnoreCase("spawn")) {
                    dest = event.spawn();
                } else {
                    dest = event.checkpoint(args[1]);
                    if (dest == null) {
                        p.sendMessage(plugin.message("event-checkpoint-unknown", "%name%", args[1]));
                        return true;
                    }
                }
                p.teleportAsync(dest);
            }
            default -> p.sendMessage(plugin.message("event-usage"));
        }
        return true;
    }

    private boolean inEvent(Player p) {
        if (event.isEventWorld(p.getWorld())) return true;
        p.sendMessage(plugin.message("event-wrong-world"));
        return false;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("skyhub.admin")) return out;
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            for (String s : List.of("set", "delete", "list", "tp", "close", "open", "status")) if (s.startsWith(last)) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
            for (String s : List.of("spawn", "checkpoint")) if (s.startsWith(last)) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("delete")) {
            if ("checkpoint".startsWith(last)) out.add("checkpoint");
        } else if (args.length == 3 && args[0].equalsIgnoreCase("delete")) {
            for (String n : event.checkpointNames()) if (n.toLowerCase(Locale.ROOT).startsWith(last)) out.add(n);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("tp")) {
            if ("spawn".startsWith(last)) out.add("spawn");
            for (String n : event.checkpointNames()) if (n.toLowerCase(Locale.ROOT).startsWith(last)) out.add(n);
        }
        return out;
    }
}
