package fr.skyhub.jump;

import fr.skyhub.SkyHubPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Jump infini.
 * <ul>
 *   <li>/jump dall : donne une plaque de pression en or ; posée, elle devient une « plaque jump » ;</li>
 *   <li>un joueur qui marche dessus est téléporté au départ du jump : 3 blocs apparaissent devant lui,
 *       3 restent derrière, et à chaque nouveau bloc touché un autre apparaît (jump infini, toujours faisable) ;</li>
 *   <li>tomber = fin de la partie : le score (blocs franchis) est enregistré et le joueur revient sur la plaque ;</li>
 *   <li>/jump record : classement des 15 meilleurs scores (hologramme).</li>
 * </ul>
 * Chaque joueur a son propre parcours (décalé de 300 blocs en X) : plusieurs joueurs peuvent jouer en même temps.
 * Données dans plugins/SkyHub/jump.yml.
 */
public final class JumpModule implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final int AHEAD = 3;
    private static final int BEHIND = 3;
    private static final int SLOT_SPACING = 300;
    private static final int SLOT_MAX = 60;
    private static final int BOX = 100;
    private static final int HEIGHT_RANGE = 25;
    private static final List<Material> DEFAULT_PATTERN = List.of(Material.LIME_CONCRETE, Material.YELLOW_CONCRETE,
            Material.ORANGE_CONCRETE, Material.RED_CONCRETE, Material.PURPLE_CONCRETE);

    private final SkyHubPlugin plugin;
    private final File file;
    private YamlConfiguration data;
    private final NamespacedKey plateKey;
    private final NamespacedKey boardKey;
    private final Set<String> plates = new HashSet<>();
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final Set<Integer> usedSlots = new HashSet<>();

    private record Pos(int x, int y, int z) {
    }

    private static final class Session {
        final Player player;
        final int slot;
        final World world;
        final int originX;
        final int originZ;
        final int baseY;
        final Material[] pattern;
        final Location returnLoc;
        final Map<Integer, Pos> blocks = new LinkedHashMap<>();
        int current = 0;
        int maxIndex = 0;
        int dx = 1;
        int dz = 0;
        long graceUntil;

        Session(Player player, int slot, World world, int originX, int originY, int originZ,
                Material[] pattern, Location returnLoc) {
            this.player = player;
            this.slot = slot;
            this.world = world;
            this.originX = originX;
            this.originZ = originZ;
            this.baseY = originY;
            this.pattern = pattern;
            this.returnLoc = returnLoc;
        }

        int minY() {
            int m = Integer.MAX_VALUE;
            for (Pos p : blocks.values()) m = Math.min(m, p.y());
            return m;
        }
    }

    public JumpModule(SkyHubPlugin plugin) {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "jump.yml");
        this.plateKey = new NamespacedKey(plugin, "jump_plate");
        this.boardKey = new NamespacedKey(plugin, "jump_board");
    }

    // ------------------------------------------------------------------ démarrage / arrêt

    public void enable() {
        data = YamlConfiguration.loadConfiguration(file);
        plates.clear();
        plates.addAll(data.getStringList("plates"));
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTask(plugin, this::refreshBoard);
    }

    /** Arrêt du serveur : nettoie les parcours en cours et ramène les joueurs. */
    public void disable() {
        for (Session s : new ArrayList<>(sessions.values())) end(s, true, false);
        removeBoardEntities();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible d'écrire jump.yml : " + e.getMessage());
        }
    }

    private Component msg(String key, String... repl) {
        return plugin.message(key, repl);
    }

    // ------------------------------------------------------------------ configuration (admin)

    public ItemStack plateItem() {
        ItemStack it = new ItemStack(Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(MM.deserialize("<gold><bold>Plaque Jump"));
        meta.lore(List.of(MM.deserialize("<gray>Pose-la : qui marche dessus"), MM.deserialize("<gray>est téléporté au jump infini.")));
        meta.getPersistentDataContainer().set(plateKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    public void setStart(Location l) {
        data.set("start.world", l.getWorld().getName());
        data.set("start.x", l.getX());
        data.set("start.y", l.getY());
        data.set("start.z", l.getZ());
        data.set("start.yaw", (double) l.getYaw());
        save();
    }

    private Location start() {
        if (!data.contains("start.world")) return null;
        World w = Bukkit.getWorld(data.getString("start.world", ""));
        if (w == null) return null;
        return new Location(w, data.getDouble("start.x"), data.getDouble("start.y"), data.getDouble("start.z"),
                (float) data.getDouble("start.yaw"), 0f);
    }

    public Location startLocation() {
        return start();
    }

    /** Pattern de blocs (cyclique) : 5 matériaux au maximum. */
    public List<Material> pattern() {
        List<Material> out = new ArrayList<>();
        for (String n : data.getStringList("blocks")) {
            Material m = Material.matchMaterial(n);
            if (m != null && m.isBlock()) out.add(m);
        }
        return out.isEmpty() ? DEFAULT_PATTERN : out;
    }

    public void setPattern(List<Material> mats) {
        List<String> names = new ArrayList<>();
        for (Material m : mats) names.add(m.name());
        data.set("blocks", names);
        save();
    }

    public static boolean validBlock(Material m) {
        return m.isBlock() && m.isSolid() && !m.hasGravity() && !m.isAir() && m.isItem();
    }

    // ------------------------------------------------------------------ plaques

    private static String key(Location l) {
        return l.getWorld().getName() + ";" + l.getBlockX() + ";" + l.getBlockY() + ";" + l.getBlockZ();
    }

    private void savePlates() {
        data.set("plates", new ArrayList<>(plates));
        save();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        ItemMeta meta = e.getItemInHand().getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(plateKey, PersistentDataType.BYTE)) return;
        Player p = e.getPlayer();
        if (!p.hasPermission("skyhub.admin")) {
            e.setCancelled(true);
            return;
        }
        plates.add(key(e.getBlockPlaced().getLocation()));
        savePlates();
        p.sendMessage(msg("jump-plate-placed"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        String k = key(e.getBlock().getLocation());
        if (!plates.contains(k)) return;
        if (!e.getPlayer().hasPermission("skyhub.admin")) {
            e.setCancelled(true);
            return;
        }
        plates.remove(k);
        savePlates();
        e.setDropItems(false);
        e.getPlayer().sendMessage(msg("jump-plate-removed"));
    }

    /** Marcher sur une plaque jump lance le parcours (événement non annulé : la plaque reste enfoncée, pas de relance en boucle). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onStep(PlayerInteractEvent e) {
        if (e.getAction() != Action.PHYSICAL || e.getClickedBlock() == null) return;
        Block b = e.getClickedBlock();
        if (b.getType() != Material.LIGHT_WEIGHTED_PRESSURE_PLATE || !plates.contains(key(b.getLocation()))) return;
        begin(e.getPlayer());
    }

    // ------------------------------------------------------------------ parcours

    private void begin(Player p) {
        if (sessions.containsKey(p.getUniqueId())) return;
        Long until = cooldown.get(p.getUniqueId());
        if (until != null && until > System.currentTimeMillis()) return;
        Location st = start();
        if (st == null) {
            p.sendMessage(msg("jump-not-set"));
            cooldown.put(p.getUniqueId(), System.currentTimeMillis() + 3000);
            return;
        }
        int slot = -1;
        for (int i = 0; i < SLOT_MAX; i++) {
            if (!usedSlots.contains(i)) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            p.sendMessage(msg("jump-full"));
            return;
        }
        usedSlots.add(slot);
        List<Material> pat = pattern();
        Session s = new Session(p, slot, st.getWorld(), st.getBlockX() + slot * SLOT_SPACING,
                st.getBlockY() - 1, st.getBlockZ(), pat.toArray(new Material[0]), p.getLocation().clone());
        s.graceUntil = System.currentTimeMillis() + 4000;
        sessions.put(p.getUniqueId(), s);

        // départ : bloc 0 puis 3 blocs devant
        Pos origin = new Pos(s.originX, s.baseY, s.originZ);
        s.blocks.put(0, origin);
        place(s, 0, origin);
        for (int i = 1; i <= AHEAD; i++) addNext(s);

        Pos first = s.blocks.get(1);
        float yaw = (float) Math.toDegrees(Math.atan2(-(first.x() - origin.x()), first.z() - origin.z()));
        Location dest = new Location(s.world, origin.x() + 0.5, origin.y() + 1, origin.z() + 0.5, yaw, 0f);
        p.teleportAsync(dest).thenAccept(ok -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            p.setFallDistance(0);
            p.sendActionBar(msg("jump-start"));
        }));
    }

    private void place(Session s, int index, Pos pos) {
        Material m = s.pattern[index % s.pattern.length];
        s.world.getBlockAt(pos.x(), pos.y(), pos.z()).setType(m, false);
    }

    /** Génère le bloc suivant (toujours atteignable : écart de 1 à 2 blocs, dénivelé de -1 à +1). */
    private void addNext(Session s) {
        Pos last = s.blocks.get(s.maxIndex);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Pos chosen = null;
        int cdx = s.dx;
        int cdz = s.dz;
        for (int attempt = 0; attempt < 24 && chosen == null; attempt++) {
            int ddx = s.dx;
            int ddz = s.dz;
            int roll = r.nextInt(4);
            if (roll == 2) {          // gauche
                ddx = -s.dz;
                ddz = s.dx;
            } else if (roll == 3) {   // droite
                ddx = s.dz;
                ddz = -s.dx;
            }
            int dist = r.nextBoolean() ? 2 : 3;
            int dy = switch (r.nextInt(10)) {
                case 0, 1 -> 1;
                case 2, 3 -> -1;
                default -> 0;
            };
            if (dy == 1 && dist == 3) dist = 2;
            int side = (dist == 2 && r.nextInt(3) == 0) ? (r.nextBoolean() ? 1 : -1) : 0;
            int ny = last.y() + dy;
            if (Math.abs(ny - s.baseY) > HEIGHT_RANGE) ny = last.y() - Integer.signum(last.y() - s.baseY);
            int nx = last.x() + ddx * dist - ddz * side;
            int nz = last.z() + ddz * dist + ddx * side;
            if (Math.abs(nx - s.originX) > BOX || Math.abs(nz - s.originZ) > BOX) continue;
            if (!free(s, nx, ny, nz)) continue;
            chosen = new Pos(nx, ny, nz);
            cdx = ddx;
            cdz = ddz;
        }
        if (chosen == null) {   // dernier recours : tout droit, écart de 2
            chosen = new Pos(last.x() + s.dx * 2, last.y(), last.z() + s.dz * 2);
            cdx = s.dx;
            cdz = s.dz;
        }
        s.dx = cdx;
        s.dz = cdz;
        s.maxIndex++;
        s.blocks.put(s.maxIndex, chosen);
        place(s, s.maxIndex, chosen);
    }

    private boolean free(Session s, int x, int y, int z) {
        for (Pos q : s.blocks.values()) {
            if (Math.abs(x - q.x()) < 2 && Math.abs(z - q.z()) < 2) return false;
        }
        return s.world.getBlockAt(x, y, z).getType().isAir()
                && s.world.getBlockAt(x, y + 1, z).getType().isAir()
                && s.world.getBlockAt(x, y + 2, z).getType().isAir();
    }

    private void advance(Session s, int index) {
        s.current = index;
        while (s.maxIndex < index + AHEAD) addNext(s);
        // on garde 3 blocs derrière, les plus anciens disparaissent
        List<Integer> old = new ArrayList<>();
        for (int k : s.blocks.keySet()) if (k < index - BEHIND) old.add(k);
        for (int k : old) {
            Pos p = s.blocks.remove(k);
            s.world.getBlockAt(p.x(), p.y(), p.z()).setType(Material.AIR, false);
        }
        Player p = s.player;
        p.sendActionBar(msg("jump-score", "%score%", String.valueOf(index)));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5f, 1.0f + Math.min(1.0f, index / 60f));
    }

    /** Fin du parcours : nettoie les blocs, enregistre le score, ramène le joueur sur la plaque. */
    private void end(Session s, boolean teleportBack, boolean announce) {
        if (sessions.remove(s.player.getUniqueId(), s) == false) return;
        usedSlots.remove(s.slot);
        for (Pos p : s.blocks.values()) s.world.getBlockAt(p.x(), p.y(), p.z()).setType(Material.AIR, false);
        s.blocks.clear();
        cooldown.put(s.player.getUniqueId(), System.currentTimeMillis() + 4000);

        int score = s.current;
        int best = recordScore(s.player, score);
        if (announce && s.player.isOnline()) {
            s.player.sendMessage(msg("jump-end", "%score%", String.valueOf(score), "%best%", String.valueOf(best)));
        }
        if (teleportBack && s.player.isOnline()) {
            s.player.setFallDistance(0);
            if (Bukkit.isStopping()) s.player.teleport(s.returnLoc);
            else s.player.teleportAsync(s.returnLoc);
        }
    }

    private int recordScore(Player p, int score) {
        String base = "scores." + p.getUniqueId();
        int best = data.getInt(base + ".best", 0);
        data.set(base + ".name", p.getName());
        if (score > best) {
            best = score;
            data.set(base + ".best", best);
            save();
            refreshBoard();
        } else {
            save();
        }
        return best;
    }

    // ------------------------------------------------------------------ événements

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (sessions.isEmpty()) return;
        Session s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        Location to = e.getTo();
        if (to == null) return;
        if (!to.getWorld().equals(s.world)) {
            end(s, false, true);
            return;
        }
        // chute : fin de la partie
        if (to.getY() < s.minY() - 3) {
            end(s, true, true);
            return;
        }
        int bx = to.getBlockX();
        int bz = to.getBlockZ();
        int by = (int) Math.floor(to.getY() - 0.001);
        for (Map.Entry<Integer, Pos> en : s.blocks.entrySet()) {
            Pos p = en.getValue();
            if (p.x() == bx && p.y() == by && p.z() == bz) {
                if (en.getKey() > s.current) advance(s, en.getKey());
                return;
            }
        }
    }

    /** Toute téléportation extérieure (commande, /lobby, perle...) met fin à la partie. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Session s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null || System.currentTimeMillis() < s.graceUntil) return;
        end(s, false, true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Session s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null) end(s, false, false);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Session s = sessions.get(e.getEntity().getUniqueId());
        if (s != null) end(s, false, true);
    }

    // ------------------------------------------------------------------ classement (hologramme)

    public void setBoard(Location l) {
        removeBoardEntities();
        data.set("board.world", l.getWorld().getName());
        data.set("board.x", l.getX());
        data.set("board.y", l.getY());
        data.set("board.z", l.getZ());
        save();
        refreshBoard();
    }

    public boolean removeBoard() {
        if (!data.contains("board.world")) return false;
        removeBoardEntities();
        data.set("board", null);
        save();
        return true;
    }

    private Location boardLoc() {
        if (!data.contains("board.world")) return null;
        World w = Bukkit.getWorld(data.getString("board.world", ""));
        if (w == null) return null;
        return new Location(w, data.getDouble("board.x"), data.getDouble("board.y"), data.getDouble("board.z"));
    }

    private void removeBoardEntities() {
        Location l = boardLoc();
        if (l == null) return;
        l.getWorld().getChunkAt(l);
        for (Entity en : l.getWorld().getNearbyEntities(l, 4, 8, 4)) {
            if (en.getPersistentDataContainer().has(boardKey, PersistentDataType.BYTE)) en.remove();
        }
    }

    /** Top 15 : meilleur score de chaque joueur (en un seul parcours). */
    public List<String> topLines() {
        record Row(String name, int best) {
        }
        List<Row> rows = new ArrayList<>();
        ConfigurationSection sc = data.getConfigurationSection("scores");
        if (sc != null) {
            for (String id : sc.getKeys(false)) {
                int best = sc.getInt(id + ".best", 0);
                if (best > 0) rows.add(new Row(sc.getString(id + ".name", "?"), best));
            }
        }
        rows.sort(Comparator.comparingInt(Row::best).reversed().thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(15, rows.size()); i++) {
            Row r = rows.get(i);
            String color = i == 0 ? "<gold>" : i == 1 ? "<gray>" : i == 2 ? "<#cd7f32>" : "<yellow>";
            out.add(color + (i + 1) + ". <white>" + r.name() + " <dark_gray>- <green>" + r.best());
        }
        return out;
    }

    public void refreshBoard() {
        Location l = boardLoc();
        if (l == null) return;
        removeBoardEntities();
        StringBuilder sb = new StringBuilder("<gold><bold>TOP 15 JUMP</bold>\n<dark_gray>(meilleur score)\n");
        List<String> top = topLines();
        if (top.isEmpty()) sb.append("\n<gray>Aucun score pour l'instant");
        for (String line : top) sb.append('\n').append(line);
        final String text = sb.toString();
        l.getWorld().spawn(l, TextDisplay.class, td -> {
            td.text(MM.deserialize(text));
            td.setBillboard(Display.Billboard.CENTER);
            td.setDefaultBackground(false);
            td.setShadowed(true);
            td.setPersistent(false);
            td.getPersistentDataContainer().set(boardKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    /** Pour la complétion de /jump : noms des blocs valides commençant par un préfixe. */
    public static List<String> blockNames(String prefix) {
        List<String> out = new ArrayList<>();
        String p = prefix.toLowerCase(Locale.ROOT);
        for (Material m : Material.values()) {
            if (!validBlock(m)) continue;
            String n = m.name().toLowerCase(Locale.ROOT);
            if (n.startsWith(p)) out.add(n);
            if (out.size() >= 40) break;
        }
        return out;
    }
}
