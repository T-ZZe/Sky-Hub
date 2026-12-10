package fr.skyffa.ffa;

import fr.skyffa.SkyFfaPlugin;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Kit du World FFA (d'après la photo) : armure en diamant avec trims, épée, hache, pioche, potions,
 * perles, pommes d'or, toiles, obsidienne, bouteilles d'XP, totem en main secondaire.
 * <ul>
 *   <li>donné à l'arrivée (inventaire vide) et à chaque réapparition, avec un cooldown de
 *       {@code world-ffa.kit-cooldown-seconds} (300 = 5 min) avant de pouvoir le reprendre (/kit dans le World FFA) ;</li>
 *   <li>tous les {@code world-ffa.armor-upgrade-kills} kills (7) sans mourir, une pièce d'armure passe en
 *       netherite : bottes, casque, jambières, puis plastron (même trim, mêmes enchantements) ;</li>
 *   <li>/ffa worldkit set remplace le kit par TON inventaire, /ffa worldkit reset revient à celui-ci.</li>
 * </ul>
 */
public final class WorldFfaKit implements Listener {

    /** Ordre des améliorations en netherite. */
    private static final String[] UPGRADE_ORDER = {"BOOTS", "HELMET", "LEGGINGS", "CHESTPLATE"};
    private static final String[] PIECE_NAMES = {"bottes", "casque", "jambières", "plastron"};

    private final SkyFfaPlugin plugin;
    private final File file;
    private ItemStack[] custom;
    private final Map<UUID, Long> lastKit = new HashMap<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    /** joueur:mode -> dernière prise du kit de ce mode (/kit <mode>). */
    private final Map<String, Long> modeKit = new HashMap<>();

    public WorldFfaKit(SkyFfaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "worldffa-kit.yml");
        load();
    }

    // ------------------------------------------------------------------ kit personnalisé (admin)

    private void load() {
        custom = null;
        if (!file.isFile()) return;
        List<?> list = YamlConfiguration.loadConfiguration(file).getList("contents");
        if (list == null || list.isEmpty()) return;
        ItemStack[] arr = new ItemStack[list.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = list.get(i) instanceof ItemStack it ? it : null;
        custom = arr;
    }

    public boolean exists() {
        return true;   // il y a toujours un kit : le kit par défaut ou celui défini par un admin
    }

    public boolean isCustom() {
        return custom != null;
    }

    /** Enregistre l'inventaire du joueur comme kit du World FFA. */
    public void set(Player p) {
        ItemStack[] inv = p.getInventory().getContents();
        ItemStack[] copy = new ItemStack[inv.length];
        for (int i = 0; i < inv.length; i++) copy[i] = inv[i] == null ? null : inv[i].clone();
        custom = copy;
        YamlConfiguration y = new YamlConfiguration();
        y.set("contents", Arrays.asList(copy));
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible d'écrire worldffa-kit.yml : " + e.getMessage());
        }
    }

    /** Revient au kit par défaut (celui de la photo). */
    public void reset() {
        custom = null;
        if (file.isFile() && !file.delete()) plugin.getLogger().warning("Impossible de supprimer worldffa-kit.yml");
    }

    // ------------------------------------------------------------------ kit par défaut (photo)

    private TrimPattern trimPattern() {
        String n = plugin.getConfig().getString("world-ffa.kit-trim-pattern", "rib").toLowerCase(Locale.ROOT);
        return Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(n));
    }

    private TrimMaterial trimMaterial() {
        String n = plugin.getConfig().getString("world-ffa.kit-trim-material", "netherite").toLowerCase(Locale.ROOT);
        return Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(n));
    }

    private ItemStack armor(Material m, boolean boots) {
        ItemStack it = new ItemStack(m);
        ArmorMeta meta = (ArmorMeta) it.getItemMeta();
        TrimPattern pat = trimPattern();
        TrimMaterial mat = trimMaterial();
        if (pat != null && mat != null) meta.setTrim(new ArmorTrim(mat, pat));
        meta.addEnchant(Enchantment.PROTECTION, 4, true);
        meta.addEnchant(Enchantment.UNBREAKING, 3, true);
        meta.addEnchant(Enchantment.MENDING, 1, true);
        if (boots) meta.addEnchant(Enchantment.FEATHER_FALLING, 4, true);
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack item(Material m, int amount, Object... enchants) {
        ItemStack it = new ItemStack(m, amount);
        if (enchants.length > 0) {
            ItemMeta meta = it.getItemMeta();
            for (int i = 0; i + 1 < enchants.length; i += 2) {
                meta.addEnchant((Enchantment) enchants[i], (Integer) enchants[i + 1], true);
            }
            it.setItemMeta(meta);
        }
        return it;
    }

    private static ItemStack splash(PotionType type, int amount) {
        ItemStack it = new ItemStack(Material.SPLASH_POTION, amount);
        PotionMeta meta = (PotionMeta) it.getItemMeta();
        meta.setBasePotionType(type);
        it.setItemMeta(meta);
        return it;
    }

    /** Disposition de la photo, sans masse, lance ni trident ; le trident est remplacé par un totem. */
    private ItemStack[] defaultKit() {
        ItemStack[] c = new ItemStack[41];   // 0-8 barre, 9-35 sac, 36-39 armure (bottes..casque), 40 main secondaire
        ItemStack heal = splash(PotionType.STRONG_HEALING, 1);
        ItemStack speed = splash(PotionType.STRONG_SWIFTNESS, 1);
        ItemStack regen = splash(PotionType.REGENERATION, 1);

        // barre rapide
        c[0] = item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 5, Enchantment.FIRE_ASPECT, 2,
                Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);
        c[1] = item(Material.TORCH, 63);
        // 2 et 3 : la lance et la masse de la photo sont retirées
        c[4] = heal.clone();
        c[5] = item(Material.WATER_BUCKET, 1);
        c[6] = heal.clone();
        c[7] = item(Material.ENDER_PEARL, 16);
        c[8] = item(Material.DIAMOND_AXE, 1, Enchantment.SHARPNESS, 5, Enchantment.EFFICIENCY, 5,
                Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);

        // rangée du haut (9-17)
        c[9] = item(Material.EXPERIENCE_BOTTLE, 64);
        c[10] = item(Material.SHIELD, 1, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);
        c[11] = item(Material.OAK_PLANKS, 64);
        c[12] = heal.clone();
        c[13] = regen.clone();
        c[14] = heal.clone();
        c[15] = speed.clone();
        c[16] = item(Material.BREEZE_ROD, 64);
        c[17] = heal.clone();
        // rangée du milieu (18-26)
        c[18] = item(Material.EXPERIENCE_BOTTLE, 64);
        c[19] = item(Material.GOLDEN_APPLE, 64);
        c[20] = item(Material.COBWEB, 64);
        c[21] = heal.clone();
        c[22] = heal.clone();
        c[23] = heal.clone();
        c[24] = speed.clone();
        c[25] = item(Material.ENDER_PEARL, 16);
        c[26] = heal.clone();
        // rangée du bas (27-35)
        c[27] = item(Material.OBSIDIAN, 15);
        c[28] = item(Material.GOLDEN_APPLE, 64);
        c[29] = item(Material.COBWEB, 64);
        c[30] = item(Material.DIAMOND_PICKAXE, 1, Enchantment.EFFICIENCY, 5, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);
        c[31] = heal.clone();
        c[32] = heal.clone();
        c[33] = speed.clone();
        c[34] = item(Material.ENDER_PEARL, 16);
        c[35] = heal.clone();

        // armure en diamant (même trim sur chaque pièce)
        c[36] = armor(Material.DIAMOND_BOOTS, true);
        c[37] = armor(Material.DIAMOND_LEGGINGS, false);
        c[38] = armor(Material.DIAMOND_CHESTPLATE, false);
        c[39] = armor(Material.DIAMOND_HELMET, false);
        c[40] = new ItemStack(Material.TOTEM_OF_UNDYING);
        return c;
    }

    private ItemStack[] currentKit() {
        return custom != null ? custom : defaultKit();
    }

    // ------------------------------------------------------------------ distribution + cooldown

    private long cooldownMs() {
        return Math.max(0, plugin.getConfig().getLong("world-ffa.kit-cooldown-seconds", 300)) * 1000L;
    }

    /** Donne le kit sans tenir compte du cooldown (admin / test). */
    public void give(Player p) {
        if (!p.isOnline()) return;
        ItemStack[] kit = currentKit();
        ItemStack[] copy = new ItemStack[kit.length];
        for (int i = 0; i < copy.length; i++) copy[i] = kit[i] == null ? null : kit[i].clone();
        p.getInventory().setContents(copy);
        p.setHealth(p.getAttribute(Attribute.MAX_HEALTH).getValue());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.updateInventory();
    }

    /** Arrivée / réapparition / /kit : donne le kit si le cooldown de 5 min est écoulé, sinon dit combien il reste. */
    public boolean tryGive(Player p) {
        if (!p.isOnline()) return false;
        long now = System.currentTimeMillis();
        Long last = lastKit.get(p.getUniqueId());
        long wait = last == null ? 0 : last + cooldownMs() - now;
        if (wait > 0) {
            long s = (wait + 999) / 1000;
            p.sendMessage(plugin.message("worldkit-cooldown", "%time%", (s / 60) + " min " + String.format("%02d", s % 60) + " s"));
            return false;
        }
        lastKit.put(p.getUniqueId(), now);
        kills.remove(p.getUniqueId());
        give(p);
        p.sendMessage(plugin.message("worldkit-received"));
        return true;
    }

    // ------------------------------------------------------------------ /kit <mode> dans le World FFA

    /**
     * /kit &lt;uhc|mace|cart|pot&gt; dans le World FFA : équipe le kit de départ de ce mode (défini par les modos avec
     * /kit sp), l'ancien inventaire est vidé. Un même kit ne peut être repris qu'après
     * {@code world-ffa.mode-kit-cooldown-seconds} (180 = 3 min). Le Crystal n'est pas disponible.
     */
    public boolean tryGiveMode(Player p, FfaMode m) {
        if (!p.isOnline()) return false;
        if (m == FfaMode.CRYSTAL) {
            p.sendMessage(plugin.message("worldkit-mode-crystal"));
            return false;
        }
        ItemStack[] kit = plugin.kits().starter(m);
        if (kit == null) {
            p.sendMessage(plugin.message("worldkit-mode-none", "%zone%", m.label));
            return false;
        }
        long cd = Math.max(0, plugin.getConfig().getLong("world-ffa.mode-kit-cooldown-seconds", 180)) * 1000L;
        String k = p.getUniqueId() + ":" + m.key;
        long now = System.currentTimeMillis();
        Long last = modeKit.get(k);
        long wait = (last == null || p.hasPermission("skyhub.kit.bypass")) ? 0 : last + cd - now;
        if (wait > 0) {
            long s = (wait + 999) / 1000;
            p.sendMessage(plugin.message("worldkit-mode-cooldown", "%zone%", m.label,
                    "%time%", (s / 60) + " min " + String.format("%02d", s % 60) + " s"));
            return false;
        }
        modeKit.put(k, now);
        var inv = p.getInventory();
        ItemStack[] copy = new ItemStack[inv.getSize()];
        for (int i = 0; i < copy.length && i < kit.length; i++) copy[i] = kit[i] == null ? null : kit[i].clone();
        inv.setContents(copy);   // l'ancien inventaire est remplacé
        p.updateInventory();
        p.sendMessage(plugin.message("worldkit-mode-received", "%zone%", m.label));
        return true;
    }

    // ------------------------------------------------------------------ armure : netherite tous les 7 kills

    private static ItemStack netheriteVersion(ItemStack old) {
        Material m = Material.valueOf(old.getType().name().replace("DIAMOND_", "NETHERITE_"));
        ItemStack n = new ItemStack(m);
        ItemMeta meta = old.getItemMeta();   // enchantements + trim conservés
        if (meta instanceof Damageable d) d.setDamage(0);
        n.setItemMeta(meta);
        return n;
    }

    private void upgrade(Player p, int index) {
        if (index < 0 || index >= UPGRADE_ORDER.length) return;
        String piece = UPGRADE_ORDER[index];
        var inv = p.getInventory();
        ItemStack cur = switch (piece) {
            case "BOOTS" -> inv.getBoots();
            case "HELMET" -> inv.getHelmet();
            case "LEGGINGS" -> inv.getLeggings();
            default -> inv.getChestplate();
        };
        ItemStack up;
        if (cur != null && cur.getType().name().startsWith("DIAMOND_")) {
            up = netheriteVersion(cur);
        } else if (cur == null || cur.getType().isAir()) {
            up = netheriteVersion(armor(Material.valueOf("DIAMOND_" + piece), piece.equals("BOOTS")));
        } else {
            return;   // déjà en netherite (ou autre armure) : rien à faire
        }
        switch (piece) {
            case "BOOTS" -> inv.setBoots(up);
            case "HELMET" -> inv.setHelmet(up);
            case "LEGGINGS" -> inv.setLeggings(up);
            default -> inv.setChestplate(up);
        }
        p.sendMessage(plugin.message("worldkit-upgrade", "%kills%", String.valueOf((index + 1) * killsPerUpgrade()),
                "%piece%", PIECE_NAMES[index]));
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
    }

    private int killsPerUpgrade() {
        return Math.max(1, plugin.getConfig().getInt("world-ffa.armor-upgrade-kills", 7));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (!plugin.worldFfa().isWorld(victim.getWorld())) return;
        kills.remove(victim.getUniqueId());
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim) || !plugin.worldFfa().isWorld(killer.getWorld())) return;
        int n = kills.merge(killer.getUniqueId(), 1, Integer::sum);
        int per = killsPerUpgrade();
        if (n % per == 0) upgrade(killer, n / per - 1);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        kills.remove(e.getPlayer().getUniqueId());
        String id = e.getPlayer().getUniqueId().toString();
        modeKit.keySet().removeIf(k -> k.startsWith(id));
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        if (!plugin.worldFfa().isWorld(e.getPlayer().getWorld())) kills.remove(e.getPlayer().getUniqueId());
    }
}
