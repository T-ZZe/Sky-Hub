package fr.skystaff;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Warns, mutes et bans (fichier sanctions.yml). */
public final class Sanctions {

    public record Warn(String by, String reason, long time) {
    }

    /** Mute ou ban : until = -1 pour permanent. */
    public record Entry(long until, String reason, String by, String name) {
    }

    private final SkyStaffPlugin plugin;
    private final File file;
    private final YamlConfiguration cfg;

    public Sanctions(SkyStaffPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "sanctions.yml");
        this.cfg = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            plugin.getDataFolder().mkdirs();
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible d'écrire sanctions.yml : " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ durées

    /** 30s, 10m, 2h, 7d, 2w ou perm. Renvoie la durée en ms, -1 = permanent, -2 = invalide. */
    public static long parseDuration(String s) {
        if (s == null) return -2;
        String t = s.toLowerCase(Locale.ROOT);
        if (t.equals("perm") || t.equals("permanent") || t.equals("def")) return -1;
        if (t.length() < 2) return -2;
        long mult = switch (t.charAt(t.length() - 1)) {
            case 's' -> 1000L;
            case 'm' -> 60_000L;
            case 'h' -> 3_600_000L;
            case 'd' -> 86_400_000L;
            case 'w' -> 604_800_000L;
            default -> -1L;
        };
        if (mult < 0) return -2;
        try {
            long n = Long.parseLong(t.substring(0, t.length() - 1));
            return n > 0 ? n * mult : -2;
        } catch (NumberFormatException e) {
            return -2;
        }
    }

    public static String format(long until) {
        if (until < 0) return "définitif";
        long s = Math.max(0, (until - System.currentTimeMillis() + 999) / 1000);
        if (s >= 86400) return (s / 86400) + " j " + ((s % 86400) / 3600) + " h";
        if (s >= 3600) return (s / 3600) + " h " + ((s % 3600) / 60) + " min";
        if (s >= 60) return (s / 60) + " min " + (s % 60) + " s";
        return s + " s";
    }

    // ------------------------------------------------------------------ warns

    public int warn(UUID id, String by, String reason) {
        List<Map<String, Object>> l = new ArrayList<>();
        for (Map<?, ?> m : cfg.getMapList("warns." + id)) {
            Map<String, Object> c = new LinkedHashMap<>();
            for (Map.Entry<?, ?> en : m.entrySet()) c.put(String.valueOf(en.getKey()), en.getValue());
            l.add(c);
        }
        Map<String, Object> w = new LinkedHashMap<>();
        w.put("by", by);
        w.put("reason", reason);
        w.put("time", System.currentTimeMillis());
        l.add(w);
        cfg.set("warns." + id, l);
        save();
        return l.size();
    }

    public List<Warn> warns(UUID id) {
        List<Warn> out = new ArrayList<>();
        for (Map<?, ?> m : cfg.getMapList("warns." + id)) {
            long t;
            try {
                t = Long.parseLong(String.valueOf(m.get("time")));
            } catch (NumberFormatException e) {
                t = 0;
            }
            out.add(new Warn(String.valueOf(m.get("by")), String.valueOf(m.get("reason")), t));
        }
        return out;
    }

    public void clearWarns(UUID id) {
        cfg.set("warns." + id, null);
        save();
    }

    // ------------------------------------------------------------------ mutes / bans

    private void put(String type, UUID id, String name, long until, String reason, String by) {
        String b = type + "." + id;
        cfg.set(b + ".name", name);
        cfg.set(b + ".until", until);
        cfg.set(b + ".reason", reason);
        cfg.set(b + ".by", by);
        save();
    }

    private Entry get(String type, UUID id) {
        String b = type + "." + id;
        if (!cfg.contains(b + ".until")) return null;
        long until = cfg.getLong(b + ".until", -1);
        if (until >= 0 && until <= System.currentTimeMillis()) {   // expiré
            cfg.set(b, null);
            save();
            return null;
        }
        return new Entry(until, cfg.getString(b + ".reason", ""), cfg.getString(b + ".by", "?"), cfg.getString(b + ".name", "?"));
    }

    private boolean remove(String type, UUID id) {
        if (!cfg.contains(type + "." + id)) return false;
        cfg.set(type + "." + id, null);
        save();
        return true;
    }

    /** UUID d'une sanction à partir du pseudo enregistré (pour /pardon, /unmute d'un joueur hors ligne). */
    public UUID findByName(String type, String name) {
        var sec = cfg.getConfigurationSection(type);
        if (sec == null) return null;
        for (String k : sec.getKeys(false)) {
            if (name.equalsIgnoreCase(sec.getString(k + ".name"))) {
                try {
                    return UUID.fromString(k);
                } catch (IllegalArgumentException ignored) {
                    // clé invalide
                }
            }
        }
        return null;
    }

    public void mute(UUID id, String name, long until, String reason, String by) {
        put("mutes", id, name, until, reason, by);
    }

    public Entry mute(UUID id) {
        return get("mutes", id);
    }

    public boolean unmute(UUID id) {
        return remove("mutes", id);
    }

    public void ban(UUID id, String name, long until, String reason, String by) {
        put("bans", id, name, until, reason, by);
    }

    public Entry ban(UUID id) {
        return get("bans", id);
    }

    public boolean unban(UUID id) {
        return remove("bans", id);
    }
}
