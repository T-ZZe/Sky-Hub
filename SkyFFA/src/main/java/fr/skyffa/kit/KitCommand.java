package fr.skyffa.kit;

import fr.skyffa.SkyFfaPlugin;
import fr.skyffa.ffa.FfaMode;
import net.kyori.adventure.text.Component;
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

/** /kit, /kit set <1-3>, /kit <1-3>, /kit create <zone> (admin). */
public final class KitCommand implements CommandExecutor, TabCompleter {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final SkyFfaPlugin plugin;
    private final KitManager kits;
    private final KitGui gui;

    public KitCommand(SkyFfaPlugin plugin, KitManager kits, KitGui gui) {
        this.plugin = plugin;
        this.kits = kits;
        this.gui = gui;
    }

    private static int num(String s) {
        try {
            int n = Integer.parseInt(s);
            return n >= 1 && n <= KitManager.MAX_KITS ? n : 0;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] a) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(MM.deserialize("<red>Commande réservée aux joueurs."));
            return true;
        }

        if (a.length >= 1 && a[0].equalsIgnoreCase("create")) {
            if (!p.hasPermission("skyhub.admin")) {
                p.sendMessage(MM.deserialize("<red>Tu n'as pas la permission."));
                return true;
            }
            FfaMode z = a.length >= 2 ? FfaMode.parse(a[1]) : null;
            if (z == null) {
                p.sendMessage(MM.deserialize("<red>Usage : /kit create <uhc|mace|crystal|cart|pot>"));
                return true;
            }
            Component cd = kits.cooldownGate(p, z);
            if (cd != null) {
                p.sendMessage(cd);
                return true;
            }
            gui.openAdmin(p, z);
            return true;
        }

        // Kit de départ d'une zone (modos) : /kit sp <zone> [give|reset]
        if (a.length >= 1 && a[0].equalsIgnoreCase("sp")) {
            if (!p.hasPermission("skyhub.admin")) {
                p.sendMessage(MM.deserialize("<red>Tu n'as pas la permission."));
                return true;
            }
            FfaMode z = a.length >= 2 ? FfaMode.parse(a[1]) : null;
            if (z == null) {
                p.sendMessage(plugin.message("kit-sp-usage"));
                return true;
            }
            String act = a.length >= 3 ? a[2].toLowerCase(Locale.ROOT) : "";
            if (act.equals("reset")) {
                kits.clearStarter(z);
                p.sendMessage(plugin.message("kit-sp-reset", "%zone%", z.label));
            } else if (act.equals("give")) {
                p.sendMessage(plugin.message(kits.giveStarter(p, z) ? "kit-sp-given" : "kit-sp-none", "%zone%", z.label));
            } else {
                kits.setStarter(z, p.getInventory().getContents());
                p.sendMessage(plugin.message("kit-sp-set", "%zone%", z.label));
            }
            return true;
        }

        // Lobby FFA : /kit ouvre le choix du mode (comme la boussole)
        if (plugin.lobby().isLobby(p.getWorld())) {
            plugin.ffa().openMenu(p);
            return true;
        }

        // World FFA : /kit = le kit du World FFA (cooldown 5 min) ; /kit <mode> = le kit d'un autre mode (cooldown 3 min)
        if (plugin.worldFfa().isWorld(p.getWorld())) {
            if (a.length == 0) {
                plugin.worldKit().tryGive(p);
                return true;
            }
            FfaMode m = FfaMode.parse(a[0]);
            if (m == null) {
                p.sendMessage(plugin.message("worldkit-mode-usage"));
                return true;
            }
            plugin.worldKit().tryGiveMode(p, m);
            return true;
        }

        if (!kits.isFfa(p.getWorld())) {
            p.sendMessage(MM.deserialize("<red>Les kits sont disponibles uniquement dans le FFA."));
            return true;
        }
        FfaMode zone = kits.getMode(p.getUniqueId());
        if (zone == null) {
            p.sendMessage(MM.deserialize("<red>Choisis d'abord une zone avec le mob FFA."));
            return true;
        }

        // zone sans kit (crystal) ou cooldown de 5 min après avoir pris / sauvegardé un kit
        Component refus = kits.gate(p, zone);
        if (refus != null) {
            p.sendMessage(refus);
            return true;
        }

        if (a.length == 0) {
            gui.openBooks(p, zone);
            return true;
        }

        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("set")) {
            int n = a.length >= 2 ? num(a[1]) : 0;
            if (n == 0) {
                p.sendMessage(MM.deserialize("<red>Usage : /kit set <1-3>"));
                return true;
            }
            String err = kits.saveKit(p, zone, n);
            if (err != null) {
                p.sendMessage(MM.deserialize("<red>Kit non sauvegardé : <white>" + err
                        + "</white> n'est pas autorisé dans la zone " + zone.label + "."));
            } else {
                kits.setSelected(p.getUniqueId(), n);
                kits.startCooldown(p.getUniqueId(), zone);
                p.sendMessage(MM.deserialize("<green>Kit <white>" + n + "</white> (" + zone.label + ") sauvegardé."));
            }
            return true;
        }

        int n = sub.equals("load") ? (a.length >= 2 ? num(a[1]) : 0) : num(sub);
        if (n == 0) {
            p.sendMessage(MM.deserialize("<red>Usage : /kit, /kit set <1-3>, /kit <1-3>"));
            return true;
        }
        int r = kits.loadKit(p, zone, n);
        if (r < 0) {
            p.sendMessage(MM.deserialize("<red>Tu n'as pas encore de kit " + n + " pour la zone " + zone.label + "."));
        } else {
            kits.setSelected(p.getUniqueId(), n);
            kits.startCooldown(p.getUniqueId(), zone);
            p.sendMessage(MM.deserialize("<green>Kit <white>" + n + "</white> (" + zone.label + ") équipé."
                    + (r > 0 ? " <gray>(" + r + " objet(s) retiré(s), plus autorisé(s))" : "")));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender s, @NotNull Command c, @NotNull String l, @NotNull String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.add("set");
            out.add("load");
            out.add("1");
            out.add("2");
            out.add("3");
            if (s.hasPermission("skyhub.admin")) {
                out.add("create");
                out.add("sp");
            }
            for (FfaMode m : FfaMode.values()) {
                if (m != FfaMode.CRYSTAL) out.add(m.key);   // World FFA : /kit <mode>
            }
        } else if (a.length == 3 && a[0].equalsIgnoreCase("sp") && s.hasPermission("skyhub.admin")) {
            out.add("give");
            out.add("reset");
        } else if (a.length == 2) {
            if ((a[0].equalsIgnoreCase("create") || a[0].equalsIgnoreCase("sp")) && s.hasPermission("skyhub.admin")) {
                for (FfaMode m : FfaMode.values()) out.add(m.key);
            } else if (a[0].equalsIgnoreCase("set") || a[0].equalsIgnoreCase("load")) {
                out.add("1");
                out.add("2");
                out.add("3");
            }
        }
        String prefix = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.startsWith(prefix));
        return out;
    }
}
