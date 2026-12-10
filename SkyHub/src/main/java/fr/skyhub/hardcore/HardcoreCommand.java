package fr.skyhub.hardcore;

import fr.skyhub.SkyHubPlugin;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

public class HardcoreCommand implements CommandExecutor, TabCompleter {
    private final SkyHubPlugin pl;

    public HardcoreCommand(SkyHubPlugin pl) {
        this.pl = pl;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        // /hardcore close | open | status : utilisable aussi depuis la console
        if (a.length >= 1) {
            if (!s.hasPermission("hardcore.admin")) {
                s.sendMessage(Gui.MM.deserialize("<red>Permission refusée."));
                return true;
            }
            switch (a[0].toLowerCase(java.util.Locale.ROOT)) {
                case "close", "fermer" -> pl.hardcoreAccess().close(s);
                case "open", "ouvrir" -> pl.hardcoreAccess().open(s);
                case "status", "etat", "état" -> pl.hardcoreAccess().status(s);
                default -> s.sendMessage(pl.message("hardcore-usage"));
            }
            return true;
        }
        if (!(s instanceof Player p)) {
            s.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        if (!p.hasPermission("hardcore.admin")) {
            p.sendMessage(Gui.MM.deserialize("<red>Permission refusée."));
            return true;
        }
        Gui.openMain(pl, p);
        return true;
    }

    @Override
    public java.util.List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (a.length == 1 && s.hasPermission("hardcore.admin")) {
            for (String x : java.util.List.of("close", "open", "status")) {
                if (x.startsWith(a[0].toLowerCase(java.util.Locale.ROOT))) out.add(x);
            }
        }
        return out;
    }
}
