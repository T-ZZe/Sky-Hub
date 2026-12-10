package fr.skyffa.ffa;

import fr.skyffa.SkyFfaPlugin;
import net.kyori.adventure.text.minimessage.MiniMessage;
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
 * /ffa spawn &lt;zone&gt; : (admin) définit le spawn de la zone là où tu es (ancien /l ffa spawn).
 * /ffa classement <zone> [kills|morts|streak] : (admin) pose un classement cliquable (heure / jour / semaine / mois) ;
 *                       /ffa classement remove retire le plus proche.
 * /ffa worldkit set|give : (admin) définit (copie de ton inventaire) / te donne le kit du World FFA.
 * /ffa worldffa [info|newzone] : (admin) infos / force le changement de zone du World FFA.
 * /ffa reload         : (admin) recharge la config.
 * /ffa menu           : ouvre le choix de zone. Réservé au mob FFA du hub de SkyHub (et aux admins).
 */
public final class FfaCommand implements CommandExecutor, TabCompleter {

    /** Posée par SkyHub quand un joueur clique sur le mob FFA du hub. */
    private static final String HUB_CLICK = "skyhub_ffa_menu";
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final SkyFfaPlugin plugin;

    public FfaCommand(SkyFfaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("skyhub.admin");

        switch (sub) {
            case "menu" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(plugin.message("players-only"));
                    return true;
                }
                if (!admin && !p.hasMetadata(HUB_CLICK)) {
                    sender.sendMessage(plugin.message("no-permission"));
                    return true;
                }
                // le mob FFA du hub envoie sur la plateforme du lobby FFA (la boussole ouvre ensuite le choix du mode)
                if (plugin.lobby().enabled() && !plugin.lobby().isLobby(p.getWorld())) plugin.lobby().enter(p);
                else plugin.ffa().openMenu(p);
            }
            case "token", "tokens" -> {
                if (!admin) {
                    sender.sendMessage(plugin.message("no-permission"));
                    return true;
                }
                String act = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "";
                org.bukkit.entity.Player target = args.length >= 3 ? org.bukkit.Bukkit.getPlayerExact(args[2]) : null;
                if (target == null) {
                    sender.sendMessage(plugin.message("token-usage"));
                    return true;
                }
                if (act.equals("give")) {
                    int n = 1;
                    try {
                        if (args.length >= 4) n = Math.max(1, Math.min(1000, Integer.parseInt(args[3])));
                    } catch (NumberFormatException ex) {
                        n = 1;
                    }
                    boolean world = args.length >= 5 && args[4].equalsIgnoreCase("world");
                    plugin.tokens().give(target, world ? fr.skyffa.token.FfaTokens.WORLD : fr.skyffa.token.FfaTokens.FFA, n);
                    sender.sendMessage(plugin.message("token-given", "%amount%", String.valueOf(n), "%player%", target.getName()));
                } else if (act.equals("ec") || act.equals("balance")) {
                    sender.sendMessage(plugin.message("token-balance", "%player%", target.getName(),
                            "%ec%", String.valueOf(plugin.tokens().stored(target.getUniqueId())),
                            "%ffa%", String.valueOf(plugin.tokens().count(target, fr.skyffa.token.FfaTokens.FFA)),
                            "%world%", String.valueOf(plugin.tokens().count(target, fr.skyffa.token.FfaTokens.WORLD))));
                } else {
                    sender.sendMessage(plugin.message("token-usage"));
                }
            }
            case "spawn" -> {
                if (!admin) {
                    sender.sendMessage(plugin.message("no-permission"));
                    return true;
                }
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(plugin.message("players-only"));
                    return true;
                }
                FfaMode mode = args.length >= 2 ? FfaMode.parse(args[1]) : null;
                if (mode == null) {
                    p.sendMessage(MM.deserialize("<yellow>/ffa spawn <uhc|mace|crystal|cart|pot> <gray>- définit le spawn de la zone là où tu es"));
                    return true;
                }
                if (!plugin.ffa().isFfa(p.getWorld())) {
                    p.sendMessage(MM.deserialize("<red>Va dans le monde FFA (<white>" + plugin.ffa().ffaWorldName()
                            + "</white>) pour définir ce spawn."));
                    return true;
                }
                plugin.ffa().setSpawn(mode, p.getLocation());
                p.sendMessage(MM.deserialize("<green>Spawn de la zone " + mode.colored() + "<green> défini ici."));
            }
            case "classement", "classbord", "leaderboard", "top" -> {
                if (!admin) {
                    sender.sendMessage(plugin.message("no-permission"));
                    return true;
                }
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(plugin.message("players-only"));
                    return true;
                }
                if (args.length >= 2 && (args[1].equalsIgnoreCase("remove") || args[1].equalsIgnoreCase("delete")
                        || args[1].equalsIgnoreCase("supprimer"))) {
                    p.sendMessage(plugin.message(plugin.stats().removeNearest(p.getLocation(), 8)
                            ? "ffa-board-removed" : "ffa-board-none"));
                    return true;
                }
                String mode = args.length >= 2 ? FfaStats.parseMode(args[1]) : null;
                if (mode == null) {
                    p.sendMessage(plugin.message("ffa-board-usage"));
                    return true;
                }
                String type = "kills";
                if (args.length >= 3) {
                    String t = args[2].toLowerCase(Locale.ROOT);
                    if (t.equals("morts") || t.equals("mort") || t.equals("deaths") || t.equals("death")) type = "deaths";
                    else if (t.equals("streak") || t.equals("winstreak") || t.equals("serie") || t.equals("série") || t.equals("ws")) type = "streak";
                }
                plugin.stats().create(mode, type, p.getLocation().add(0, 2.5, 0));
                p.sendMessage(plugin.message("ffa-board-created"));
            }
            case "worldkit" -> {
                if (!admin) {
                    sender.sendMessage(plugin.message("no-permission"));
                    return true;
                }
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(plugin.message("players-only"));
                    return true;
                }
                String act = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "";
                if (act.equals("set")) {
                    plugin.worldKit().set(p);
                    p.sendMessage(plugin.message("worldkit-set"));
                } else if (act.equals("give")) {
                    plugin.worldKit().give(p);
                    p.sendMessage(plugin.message("worldkit-given"));
                } else if (act.equals("reset")) {
                    plugin.worldKit().reset();
                    p.sendMessage(plugin.message("worldkit-reset"));
                } else {
                    p.sendMessage(plugin.message("worldkit-usage"));
                }
            }
            case "worldffa" -> {
                if (!admin) {
                    sender.sendMessage(plugin.message("no-permission"));
                    return true;
                }
                String act = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "info";
                if (act.equals("newzone")) {
                    plugin.worldFfa().changeZone();
                    sender.sendMessage(MM.deserialize("<green>Changement de zone du World FFA lancé."));
                } else {
                    sender.sendMessage(MM.deserialize(plugin.worldFfa().info()));
                }
            }
            case "reload" -> {
                if (!admin) {
                    sender.sendMessage(plugin.message("no-permission"));
                    return true;
                }
                plugin.reloadConfig();
                sender.sendMessage(plugin.message("reloaded"));
            }
            default -> sender.sendMessage(MM.deserialize(
                    admin ? "<yellow>/ffa spawn <zone> | /ffa menu | /ffa classement <zone> [kills|morts|streak] | /ffa worldkit set|give|reset | /ffa worldffa [info|newzone] | /ffa token give|ec <joueur> | /ffa reload" : "<yellow>/spawn <gray>- retour au spawn de ta zone"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("skyhub.admin")) return out;
        if (args.length == 1) {
            for (String s : List.of("spawn", "menu", "classement", "worldkit", "worldffa", "token", "reload")) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("classement") || args[0].equalsIgnoreCase("classbord"))) {
            for (String s : List.of("uhc", "mace", "crystal", "cart", "pot", "worldffa", "remove")) {
                if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("classement") || args[0].equalsIgnoreCase("classbord"))) {
            for (String s : List.of("kills", "morts", "streak")) {
                if (s.startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("worldkit")) {
            for (String s : List.of("set", "give", "reset")) {
                if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("token")) {
            for (String s : List.of("give", "ec")) {
                if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("token")) {
            for (org.bukkit.entity.Player pl : org.bukkit.Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(pl.getName());
            }
        } else if (args.length == 5 && args[0].equalsIgnoreCase("token") && "world".startsWith(args[4].toLowerCase(Locale.ROOT))) {
            out.add("world");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("worldffa")) {
            for (String s : List.of("info", "newzone")) {
                if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            for (FfaMode m : FfaMode.values()) {
                if (m.key.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(m.key);
            }
        }
        return out;
    }
}
