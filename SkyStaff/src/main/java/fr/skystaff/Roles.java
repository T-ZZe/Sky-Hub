package fr.skystaff;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Grades du staff (/perm, réservé aux OP) : Helper, Modérateur, Admin. Les OP et la console ont tous les droits.
 * <ul>
 *   <li>Helper : se téléporter aux joueurs, kick ;</li>
 *   <li>Modérateur : téléportation, kick, warn, ban, mute, freeze, vanish, invsee ;</li>
 *   <li>Admin : tout (y compris effacer les warns).</li>
 * </ul>
 * Hiérarchie : on ne peut sanctionner (kick, ban, mute, warn, freeze) qu'un joueur de grade strictement inférieur ;
 * seul un Admin peut sanctionner un autre Admin ; personne (sauf un OP) ne peut sanctionner un OP.
 */
public final class Roles {

    public enum Action { STAFF, TP, KICK, WARN, WARNS, MUTE, BAN, FREEZE, VANISH, INVSEE, CLEARWARNS }

    public enum Role {
        HELPER(1, "Helper", "<green>", EnumSet.of(Action.STAFF, Action.TP, Action.KICK)),
        MODERATOR(2, "Modérateur", "<gold>", EnumSet.of(Action.STAFF, Action.TP, Action.KICK, Action.WARN, Action.WARNS,
                Action.MUTE, Action.BAN, Action.FREEZE, Action.VANISH, Action.INVSEE)),
        ADMIN(3, "Admin", "<red>", EnumSet.allOf(Action.class));

        public final int level;
        public final String label;
        public final String color;
        private final Set<Action> actions;

        Role(int level, String label, String color, Set<Action> actions) {
            this.level = level;
            this.label = label;
            this.color = color;
            this.actions = actions;
        }

        public String colored() {
            return color + label + "</" + color.substring(1);
        }

        public static Role parse(String s) {
            if (s == null) return null;
            return switch (s.toLowerCase(Locale.ROOT).replace("é", "e").replace("è", "e")) {
                case "helper", "aide" -> HELPER;
                case "modo", "mod", "moderator", "moderateur" -> MODERATOR;
                case "admin", "administrateur", "administrator" -> ADMIN;
                default -> null;
            };
        }
    }

    private final SkyStaffPlugin plugin;
    private final File file;
    private final Map<UUID, Role> roles = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();

    public Roles(SkyStaffPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "roles.yml");
        ConfigurationSection s = YamlConfiguration.loadConfiguration(file).getConfigurationSection("roles");
        if (s != null) {
            for (String k : s.getKeys(false)) {
                try {
                    Role r = Role.parse(s.getString(k + ".role"));
                    if (r == null) continue;
                    UUID id = UUID.fromString(k);
                    roles.put(id, r);
                    names.put(id, s.getString(k + ".name", "?"));
                } catch (IllegalArgumentException ignored) {
                    // clé invalide
                }
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Role> en : roles.entrySet()) {
            y.set("roles." + en.getKey() + ".role", en.getValue().name());
            y.set("roles." + en.getKey() + ".name", names.getOrDefault(en.getKey(), "?"));
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible d'écrire roles.yml : " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ grades

    public Role get(UUID id) {
        return roles.get(id);
    }

    public void set(UUID id, String name, Role r) {
        roles.put(id, r);
        names.put(id, name);
        save();
        refresh(id);
    }

    public boolean remove(UUID id) {
        boolean had = roles.remove(id) != null;
        if (had) {
            save();
            refresh(id);
        }
        return had;
    }

    public UUID findByName(String name) {
        for (Map.Entry<UUID, String> en : names.entrySet()) {
            if (roles.containsKey(en.getKey()) && en.getValue().equalsIgnoreCase(name)) return en.getKey();
        }
        return null;
    }

    public Map<UUID, Role> all() {
        return roles;
    }

    public String name(UUID id) {
        return names.getOrDefault(id, "?");
    }

    /** Un grade retiré / changé : le mode staff et le vanish suivent. */
    private void refresh(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p != null && plugin.staffMode() != null && plugin.staffMode().isActive(p) && !can(p, Action.STAFF)) {
            plugin.staffMode().disable(p);
        }
        if (plugin.moderation() != null) {
            if (p != null && !can(p, Action.VANISH) && plugin.moderation().isVanished(p)) plugin.moderation().setVanish(p, false);
            plugin.moderation().refreshVanish();
        }
    }

    // ------------------------------------------------------------------ droits

    /** Console et OP : tout. Sinon selon le grade. */
    public boolean can(CommandSender s, Action a) {
        if (!(s instanceof Player p)) return true;
        if (p.isOp()) return true;
        Role r = roles.get(p.getUniqueId());
        return r != null && r.actions.contains(a);
    }

    /** OP ou membre du staff (un grade). */
    public boolean isStaff(CommandSender s) {
        if (!(s instanceof Player p)) return true;
        return p.isOp() || roles.containsKey(p.getUniqueId());
    }

    private int level(OfflinePlayer t) {
        if (t.isOp()) return 100;
        Role r = roles.get(t.getUniqueId());
        return r == null ? 0 : r.level;
    }

    /** Hiérarchie : peut-on sanctionner ce joueur ? */
    public boolean canPunish(CommandSender s, OfflinePlayer target) {
        if (!(s instanceof Player p)) return true;
        if (p.isOp()) return true;
        if (p.getUniqueId().equals(target.getUniqueId())) return false;
        int mine = level(p);
        int theirs = level(target);
        if (theirs >= 100) return false;                       // un OP n'est sanctionnable que par un OP
        if (mine >= Role.ADMIN.level) return true;             // un Admin peut sanctionner tous les non-OP
        return mine > theirs;
    }
}
