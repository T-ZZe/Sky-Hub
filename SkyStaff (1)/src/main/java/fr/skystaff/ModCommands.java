package fr.skystaff;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** /staff /freeze /vanish /warn /warns /clearwarns /mute /unmute /kick /ban /pardon /invsee. */
public final class ModCommands implements CommandExecutor, TabCompleter {

    private final SkyStaffPlugin plugin;

    public ModCommands(SkyStaffPlugin plugin) {
        this.plugin = plugin;
    }

    private static void say(CommandSender s, String mm) {
        s.sendMessage(SkyStaffPlugin.mm(mm));
    }

    private static String join(String[] a, int from, String def) {
        if (a.length <= from) return def;
        String s = String.join(" ", Arrays.copyOfRange(a, from, a.length)).trim();
        return s.isEmpty() ? def : s;
    }

    /** Joueur connecté ou déjà vu sur le serveur (pour les sanctions hors ligne). */
    private OfflinePlayer resolve(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        return Bukkit.getOfflinePlayerIfCached(name);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] a) {
        Roles.Action need = switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "freeze" -> Roles.Action.FREEZE;
            case "vanish" -> Roles.Action.VANISH;
            case "warn" -> Roles.Action.WARN;
            case "warns" -> Roles.Action.WARNS;
            case "clearwarns" -> Roles.Action.CLEARWARNS;
            case "mute", "unmute" -> Roles.Action.MUTE;
            case "kick" -> Roles.Action.KICK;
            case "ban", "pardon" -> Roles.Action.BAN;
            case "invsee" -> Roles.Action.INVSEE;
            default -> Roles.Action.STAFF;
        };
        if (!plugin.roles().can(sender, need)) {
            say(sender, "<red>Ton grade ne te permet pas cette commande.");
            return true;
        }
        String by = sender.getName();
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "staff" -> {
                if (!(sender instanceof Player p)) {
                    say(sender, "<red>Commande réservée aux joueurs.");
                    return true;
                }
                boolean off = a.length >= 1 && a[0].equalsIgnoreCase("off");
                if (plugin.staffMode().isActive(p) || off) plugin.staffMode().disable(p);
                else plugin.staffMode().enable(p);
            }
            case "vanish" -> {
                if (!(sender instanceof Player p)) {
                    say(sender, "<red>Commande réservée aux joueurs.");
                    return true;
                }
                boolean on = !plugin.moderation().isVanished(p);
                plugin.moderation().setVanish(p, on);
                say(p, on ? "<green>Vanish activé." : "<gray>Vanish désactivé.");
            }
            case "freeze" -> {
                Player t = a.length >= 1 ? Bukkit.getPlayerExact(a[0]) : null;
                if (t == null) {
                    say(sender, "<red>/freeze <joueur> <gray>(joueur connecté)");
                    return true;
                }
                if (deny(sender, t)) return true;
                plugin.moderation().toggleFreeze(t, by);
            }
            case "invsee" -> {
                Player t = a.length >= 1 ? Bukkit.getPlayerExact(a[0]) : null;
                if (!(sender instanceof Player p) || t == null) {
                    say(sender, "<red>/invsee <joueur> <gray>(joueur connecté, depuis le jeu)");
                    return true;
                }
                p.openInventory(t.getInventory());
            }
            case "warn" -> {
                OfflinePlayer t = a.length >= 1 ? resolve(a[0]) : null;
                if (t == null) {
                    say(sender, "<red>/warn <joueur> <raison>");
                    return true;
                }
                if (deny(sender, t)) return true;
                String reason = join(a, 1, plugin.getConfig().getString("warn-reason", "Comportement inapproprié"));
                plugin.gui().applyWarn(by, t.getUniqueId(), a[0], reason);
            }
            case "warns" -> {
                OfflinePlayer t = a.length >= 1 ? resolve(a[0]) : null;
                if (t == null) {
                    say(sender, "<red>/warns <joueur>");
                    return true;
                }
                List<Sanctions.Warn> l = plugin.sanctions().warns(t.getUniqueId());
                if (l.isEmpty()) {
                    say(sender, "<gray>Aucun warn pour <white>" + SkyStaffPlugin.esc(a[0]));
                    return true;
                }
                say(sender, "<gold>Warns de <white>" + SkyStaffPlugin.esc(a[0]) + "</white> (" + l.size() + ") :");
                SimpleDateFormat f = new SimpleDateFormat("dd/MM/yyyy HH:mm");
                for (int i = 0; i < l.size(); i++) {
                    Sanctions.Warn w = l.get(i);
                    say(sender, "<yellow>" + (i + 1) + ".</yellow> <gray>" + f.format(new Date(w.time())) + " par <white>"
                            + SkyStaffPlugin.esc(w.by()) + "</white> : <white>" + SkyStaffPlugin.esc(w.reason()));
                }
            }
            case "clearwarns" -> {
                OfflinePlayer t = a.length >= 1 ? resolve(a[0]) : null;
                if (t == null) {
                    say(sender, "<red>/clearwarns <joueur>");
                    return true;
                }
                plugin.sanctions().clearWarns(t.getUniqueId());
                plugin.notifyStaff("<yellow>" + SkyStaffPlugin.esc(by) + "</yellow> a effacé les warns de <white>" + SkyStaffPlugin.esc(a[0]));
            }
            case "mute" -> {
                OfflinePlayer t = a.length >= 1 ? resolve(a[0]) : null;
                if (t == null) {
                    say(sender, "<red>/mute <joueur> [durée|perm] [raison] <gray>(ex : 30m, 2h, 7d)");
                    return true;
                }
                if (deny(sender, t)) return true;
                long dur = a.length >= 2 ? Sanctions.parseDuration(a[1]) : -1;
                int reasonFrom = (a.length >= 2 && dur != -2) ? 2 : 1;
                if (dur == -2) dur = -1;
                String reason = join(a, reasonFrom, "Non précisée");
                long until = dur < 0 ? -1 : System.currentTimeMillis() + dur;
                plugin.sanctions().mute(t.getUniqueId(), a[0], until, reason, by);
                Player on = t.getPlayer();
                if (on != null) on.sendMessage(SkyStaffPlugin.mm("<red>Tu as été rendu muet (" + Sanctions.format(until) + ") : <white>" + SkyStaffPlugin.esc(reason)));
                plugin.notifyStaff("<yellow>" + SkyStaffPlugin.esc(by) + "</yellow> a mute <white>" + SkyStaffPlugin.esc(a[0])
                        + "</white> <gray>(" + Sanctions.format(until) + ") : " + SkyStaffPlugin.esc(reason));
            }
            case "unmute" -> {
                UUID id = a.length >= 1 ? target(a[0], "mutes") : null;
                if (id == null || !plugin.sanctions().unmute(id)) {
                    say(sender, "<red>Ce joueur n'est pas muet. <gray>/unmute <joueur>");
                    return true;
                }
                Player on = Bukkit.getPlayer(id);
                if (on != null) on.sendMessage(SkyStaffPlugin.mm("<green>Tu peux de nouveau parler."));
                plugin.notifyStaff("<yellow>" + SkyStaffPlugin.esc(by) + "</yellow> a unmute <white>" + SkyStaffPlugin.esc(a[0]));
            }
            case "kick" -> {
                Player t = a.length >= 1 ? Bukkit.getPlayerExact(a[0]) : null;
                if (t == null) {
                    say(sender, "<red>/kick <joueur> [raison]");
                    return true;
                }
                if (deny(sender, t)) return true;
                String reason = join(a, 1, "Expulsé par le staff");
                t.kick(SkyStaffPlugin.mm("<red><bold>Tu as été expulsé.</bold>\n\n<gray>Raison : <white>" + SkyStaffPlugin.esc(reason)));
                plugin.notifyStaff("<yellow>" + SkyStaffPlugin.esc(by) + "</yellow> a kick <white>" + SkyStaffPlugin.esc(a[0])
                        + "</white> <gray>: " + SkyStaffPlugin.esc(reason));
            }
            case "ban" -> {
                OfflinePlayer t = a.length >= 1 ? resolve(a[0]) : null;
                if (t == null) {
                    say(sender, "<red>/ban <joueur> [durée|perm] [raison] <gray>(le joueur doit s'être déjà connecté)");
                    return true;
                }
                if (deny(sender, t)) return true;
                long dur = a.length >= 2 ? Sanctions.parseDuration(a[1]) : -1;
                int reasonFrom = (a.length >= 2 && dur != -2) ? 2 : 1;
                if (dur == -2) dur = -1;
                String reason = join(a, reasonFrom, "Non précisée");
                long until = dur < 0 ? -1 : System.currentTimeMillis() + dur;
                plugin.sanctions().ban(t.getUniqueId(), a[0], until, reason, by);
                Player on = t.getPlayer();
                if (on != null) on.kick(Moderation.banScreen(new Sanctions.Entry(until, reason, by, a[0])));
                plugin.notifyStaff("<yellow>" + SkyStaffPlugin.esc(by) + "</yellow> a banni <white>" + SkyStaffPlugin.esc(a[0])
                        + "</white> <gray>(" + Sanctions.format(until) + ") : " + SkyStaffPlugin.esc(reason));
            }
            case "pardon" -> {
                UUID id = a.length >= 1 ? target(a[0], "bans") : null;
                if (id == null || !plugin.sanctions().unban(id)) {
                    say(sender, "<red>Ce joueur n'est pas banni. <gray>/pardon <joueur>");
                    return true;
                }
                plugin.notifyStaff("<yellow>" + SkyStaffPlugin.esc(by) + "</yellow> a débanni <white>" + SkyStaffPlugin.esc(a[0]));
            }
            default -> {
            }
        }
        return true;
    }

    /** Hiérarchie des grades : refuse si la cible a un grade supérieur ou égal (un Admin ne peut être touché que par un Admin/OP). */
    private boolean deny(CommandSender sender, OfflinePlayer target) {
        if (plugin.roles().canPunish(sender, target)) return false;
        say(sender, "<red>Tu ne peux pas sanctionner ce joueur : son grade est supérieur ou égal au tien.");
        return true;
    }

    /** UUID d'une sanction : d'après le pseudo enregistré, sinon le joueur connu. */
    private UUID target(String name, String type) {
        UUID id = plugin.sanctions().findByName(type, name);
        if (id != null) return id;
        OfflinePlayer op = resolve(name);
        return op == null ? null : op.getUniqueId();
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] a) {
        List<String> out = new ArrayList<>();
        if (!plugin.roles().isStaff(sender)) return out;
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("staff")) {
            if (a.length == 1) out.add("off");
        } else if (a.length == 1 && !name.equals("vanish")) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        } else if (a.length == 2 && (name.equals("mute") || name.equals("ban"))) {
            out.addAll(List.of("30m", "2h", "1d", "7d", "perm"));
        }
        String prefix = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
