package fr.skyffa.ffa;

import fr.skyffa.SkyFfaPlugin;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Statistiques du FFA (kills et morts par zone) et classements en hologramme.
 * <ul>
 *   <li>chaque mort dans une zone FFA (ou le World FFA) est enregistrée avec son horodatage
 *       (fichier ffa-stats.log, 31 jours conservés) ;</li>
 *   <li>/ffa classement &lt;zone&gt; [kills|morts|streak] pose un classement : cliquer dessus change la période
 *       (heure, jour, semaine, mois).</li>
 * </ul>
 */
public final class FfaStats implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final long HOUR = 3_600_000L;
    private static final long[] WINDOWS = {HOUR, 24 * HOUR, 7 * 24 * HOUR, 30 * 24 * HOUR};
    private static final String[] PERIODS = {"Dernière heure", "Dernier jour", "Dernière semaine", "Dernier mois"};
    private static final long KEEP = 31 * 24 * HOUR;
    private static final int ROWS = 10;

    private record Entry(long ts, String mode, String killer, String victim, String killerName, String victimName) {
    }

    private static final class Board {
        final String id;
        final String mode;
        final String type;
        final Location loc;
        int period;

        Board(String id, String mode, String type, Location loc, int period) {
            this.id = id;
            this.mode = mode;
            this.type = type;
            this.loc = loc;
            this.period = period;
        }
    }

    private final SkyFfaPlugin plugin;
    private final Path logPath;
    private final File boardsFile;
    private final NamespacedKey boardKey;
    private final Object ioLock = new Object();
    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, Board> boards = new LinkedHashMap<>();
    private final Map<String, UUID> texts = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();

    public FfaStats(SkyFfaPlugin plugin) {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        this.logPath = new File(plugin.getDataFolder(), "ffa-stats.log").toPath();
        this.boardsFile = new File(plugin.getDataFolder(), "ffa-boards.yml");
        this.boardKey = new NamespacedKey(plugin, "ffa_board");
    }

    // ------------------------------------------------------------------ démarrage / arrêt

    public void start() {
        loadLog();
        // les mondes sont chargés : on pose les classements au tick suivant
        Bukkit.getScheduler().runTask(plugin, () -> {
            loadBoards();
            for (Board b : boards.values()) spawnBoard(b);
        });
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Board b : boards.values()) refresh(b);
        }, 1200L, 1200L);
    }

    public void stop() {
        for (Board b : boards.values()) removeEntities(b);
    }

    private void loadLog() {
        entries.clear();
        if (!Files.exists(logPath)) return;
        long limit = System.currentTimeMillis() - KEEP;
        boolean pruned = false;
        try {
            for (String line : Files.readAllLines(logPath, StandardCharsets.UTF_8)) {
                String[] p = line.split(";", -1);
                if (p.length < 6) continue;
                try {
                    long ts = Long.parseLong(p[0]);
                    if (ts < limit) {
                        pruned = true;
                        continue;
                    }
                    entries.add(new Entry(ts, p[1], p[2], p[3], p[4], p[5]));
                } catch (NumberFormatException ignored) {
                    pruned = true;
                }
            }
            if (pruned) {
                List<String> keep = new ArrayList<>();
                for (Entry e : entries) keep.add(line(e));
                Files.write(logPath, keep, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Lecture de ffa-stats.log impossible : " + e.getMessage());
        }
    }

    private static String line(Entry e) {
        return e.ts() + ";" + e.mode() + ";" + e.killer() + ";" + e.victim() + ";" + e.killerName() + ";" + e.victimName();
    }

    private void append(Entry e) {
        entries.add(e);
        String text = line(e) + "\n";
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            synchronized (ioLock) {
                try {
                    Files.writeString(logPath, text, StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                } catch (IOException ex) {
                    plugin.getLogger().warning("Écriture de ffa-stats.log impossible : " + ex.getMessage());
                }
            }
        });
    }

    // ------------------------------------------------------------------ enregistrement des morts

    /** Clé du mode où se trouve le joueur : zone FFA (uhc, mace...), "worldffa", ou null. */
    private String modeKey(Player p) {
        World w = p.getWorld();
        if (plugin.worldFfa().isWorld(w)) return "worldffa";
        if (!plugin.ffa().isFfa(w)) return null;
        FfaMode m = plugin.kits().getMode(p.getUniqueId());
        return m == null ? null : m.key;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        String mode = modeKey(victim);
        if (mode == null) return;
        Player killer = victim.getKiller();
        boolean kill = killer != null && !killer.equals(victim);
        append(new Entry(System.currentTimeMillis(), mode,
                kill ? killer.getUniqueId().toString() : "-", victim.getUniqueId().toString(),
                kill ? killer.getName() : "-", victim.getName()));
    }

    // ------------------------------------------------------------------ classements

    /** zone (uhc, mace, crystal, cart, pot) ou worldffa -> clé, sinon null. */
    public static String parseMode(String s) {
        if (s == null) return null;
        String n = s.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        if (n.equals("worldffa") || n.equals("world") || n.equals("wffa")) return "worldffa";
        FfaMode m = FfaMode.parse(s);
        return m == null ? null : m.key;
    }

    private static String modeLabel(String key) {
        if (key.equals("worldffa")) return "<green>World FFA</green>";
        FfaMode m = FfaMode.parse(key);
        return m == null ? key : m.colored();
    }

    private List<String> top(String mode, boolean deaths, int period) {
        long since = System.currentTimeMillis() - WINDOWS[period];
        Map<String, Integer> counts = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        for (Entry e : entries) {
            if (e.ts() < since || !e.mode().equals(mode)) continue;
            String id = deaths ? e.victim() : e.killer();
            if (id.equals("-")) continue;
            counts.merge(id, 1, Integer::sum);
            names.put(id, deaths ? e.victimName() : e.killerName());
        }
        List<Map.Entry<String, Integer>> rows = new ArrayList<>(counts.entrySet());
        rows.sort((a, b) -> {
            int c = Integer.compare(b.getValue(), a.getValue());
            return c != 0 ? c : names.get(a.getKey()).compareToIgnoreCase(names.get(b.getKey()));
        });
        List<String> out = new ArrayList<>();
        String color = deaths ? "<red>" : "<green>";
        for (int i = 0; i < Math.min(ROWS, rows.size()); i++) {
            String rank = i == 0 ? "<gold>" : i == 1 ? "<gray>" : i == 2 ? "<#cd7f32>" : "<yellow>";
            out.add(rank + (i + 1) + ". <white>" + names.get(rows.get(i).getKey()) + " <dark_gray>- " + color
                    + rows.get(i).getValue());
        }
        return out;
    }

    /** Meilleure série de kills sans mourir de chaque joueur, sur la période (win streak). */
    private List<String> topStreak(String mode, int period) {
        long since = System.currentTimeMillis() - WINDOWS[period];
        Map<String, Integer> current = new HashMap<>();
        Map<String, Integer> best = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        for (Entry e : entries) {   // ordre chronologique
            if (e.ts() < since || !e.mode().equals(mode)) continue;
            if (!e.killer().equals("-")) {
                int c = current.merge(e.killer(), 1, Integer::sum);
                if (c > best.getOrDefault(e.killer(), 0)) best.put(e.killer(), c);
                names.put(e.killer(), e.killerName());
            }
            current.put(e.victim(), 0);
        }
        List<Map.Entry<String, Integer>> rows = new ArrayList<>(best.entrySet());
        rows.sort((a, b) -> {
            int c = Integer.compare(b.getValue(), a.getValue());
            return c != 0 ? c : names.get(a.getKey()).compareToIgnoreCase(names.get(b.getKey()));
        });
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(ROWS, rows.size()); i++) {
            String rank = i == 0 ? "<gold>" : i == 1 ? "<gray>" : i == 2 ? "<#cd7f32>" : "<yellow>";
            out.add(rank + (i + 1) + ". <white>" + names.get(rows.get(i).getKey()) + " <dark_gray>- <aqua>"
                    + rows.get(i).getValue());
        }
        return out;
    }

    private Component text(Board b) {
        StringBuilder sb = new StringBuilder();
        sb.append(switch (b.type) {
            case "deaths" -> "<red><bold>TOP MORTS</bold> ";
            case "streak" -> "<aqua><bold>TOP WIN STREAK</bold> ";
            default -> "<gold><bold>TOP KILLS</bold> ";
        }).append(modeLabel(b.mode)).append('\n');
        if (b.type.equals("streak")) sb.append("<dark_gray>(kills d'affilée sans mourir)</dark_gray>\n");
        sb.append("<gray>Période : <aqua>").append(PERIODS[b.period]).append("</aqua>\n<dark_gray>(clique pour changer)</dark_gray>\n");
        List<String> lines = b.type.equals("streak") ? topStreak(b.mode, b.period)
                : top(b.mode, b.type.equals("deaths"), b.period);
        if (lines.isEmpty()) sb.append("\n<gray>Aucune donnée sur cette période");
        for (String l : lines) sb.append('\n').append(l);
        return MM.deserialize(sb.toString());
    }

    /** Pose un classement (kills ou morts) d'une zone à cet endroit. */
    public void create(String mode, String type, Location where) {
        int n = 1;
        for (String id : boards.keySet()) {
            try {
                n = Math.max(n, Integer.parseInt(id.substring(1)) + 1);
            } catch (NumberFormatException ignored) {
                // id inattendu : ignoré
            }
        }
        Board b = new Board("b" + n, mode, type, where.clone(), 0);
        boards.put(b.id, b);
        saveBoards();
        spawnBoard(b);
    }

    /** Retire le classement le plus proche (dans le rayon donné). */
    public boolean removeNearest(Location where, double radius) {
        Board best = null;
        double bd = radius * radius;
        for (Board b : boards.values()) {
            if (!b.loc.getWorld().equals(where.getWorld())) continue;
            double d = b.loc.distanceSquared(where);
            if (d <= bd) {
                bd = d;
                best = b;
            }
        }
        if (best == null) return false;
        removeEntities(best);
        boards.remove(best.id);
        texts.remove(best.id);
        saveBoards();
        return true;
    }

    private void spawnBoard(Board b) {
        World w = b.loc.getWorld();
        if (w == null) return;
        removeEntities(b);
        TextDisplay td = w.spawn(b.loc, TextDisplay.class, d -> {
            d.text(text(b));
            d.setBillboard(Display.Billboard.CENTER);
            d.setDefaultBackground(false);
            d.setShadowed(true);
            d.setPersistent(false);
            d.getPersistentDataContainer().set(boardKey, PersistentDataType.STRING, b.id);
        });
        texts.put(b.id, td.getUniqueId());
        // zone cliquable (clic gauche ou droit) sur l'hologramme
        w.spawn(b.loc.clone().add(0, -1.7, 0), Interaction.class, i -> {
            i.setInteractionWidth(2.8f);
            i.setInteractionHeight(3.6f);
            i.setPersistent(false);
            i.getPersistentDataContainer().set(boardKey, PersistentDataType.STRING, b.id);
        });
    }

    private void removeEntities(Board b) {
        World w = b.loc.getWorld();
        if (w == null) return;
        w.getChunkAt(b.loc);
        for (Entity en : w.getNearbyEntities(b.loc, 4, 8, 4)) {
            if (b.id.equals(en.getPersistentDataContainer().get(boardKey, PersistentDataType.STRING))) en.remove();
        }
    }

    private void refresh(Board b) {
        UUID id = texts.get(b.id);
        Entity en = id == null ? null : Bukkit.getEntity(id);
        if (en instanceof TextDisplay td && td.isValid()) td.text(text(b));
        else spawnBoard(b);
    }

    // ------------------------------------------------------------------ clic = changer la période

    private Board boardOf(Entity en) {
        if (!(en instanceof Interaction)) return null;
        String id = en.getPersistentDataContainer().get(boardKey, PersistentDataType.STRING);
        return id == null ? null : boards.get(id);
    }

    private void cycle(Board b, Player p) {
        long now = System.currentTimeMillis();
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < 250) return;   // un clic peut déclencher deux événements
        lastClick.put(p.getUniqueId(), now);
        b.period = (b.period + 1) % PERIODS.length;
        saveBoards();
        refresh(b);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        p.sendActionBar(MM.deserialize("<gray>Classement : <aqua>" + PERIODS[b.period]));
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Board b = boardOf(e.getRightClicked());
        if (b == null) return;
        e.setCancelled(true);
        cycle(b, e.getPlayer());
    }

    @EventHandler
    public void onAttack(PrePlayerAttackEntityEvent e) {
        Board b = boardOf(e.getAttacked());
        if (b == null) return;
        e.setCancelled(true);
        cycle(b, e.getPlayer());
    }

    // ------------------------------------------------------------------ sauvegarde des classements

    private void saveBoards() {
        YamlConfiguration y = new YamlConfiguration();
        for (Board b : boards.values()) {
            String base = "boards." + b.id;
            y.set(base + ".mode", b.mode);
            y.set(base + ".type", b.type);
            y.set(base + ".period", b.period);
            y.set(base + ".world", b.loc.getWorld().getName());
            y.set(base + ".x", b.loc.getX());
            y.set(base + ".y", b.loc.getY());
            y.set(base + ".z", b.loc.getZ());
        }
        try {
            y.save(boardsFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Impossible d'écrire ffa-boards.yml : " + ex.getMessage());
        }
    }

    private void loadBoards() {
        boards.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(boardsFile);
        ConfigurationSection s = y.getConfigurationSection("boards");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(id);
            if (c == null) continue;
            World w = Bukkit.getWorld(c.getString("world", ""));
            if (w == null) continue;
            Location l = new Location(w, c.getDouble("x"), c.getDouble("y"), c.getDouble("z"));
            String type = c.getString("type", c.getBoolean("deaths") ? "deaths" : "kills");
            boards.put(id, new Board(id, c.getString("mode", "uhc"), type, l,
                    Math.floorMod(c.getInt("period"), PERIODS.length)));
        }
    }
}
