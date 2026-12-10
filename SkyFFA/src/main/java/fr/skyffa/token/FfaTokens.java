package fr.skyffa.token;

import fr.skyffa.SkyFfaPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tokens (étoiles du Nether) gagnés en tuant des joueurs.
 * <ul>
 *   <li><b>Zones FFA</b> (UHC, Mace, Crystal, Cart, Pot) : 1 token FFA par kill. On peut les ranger dans un
 *       Ender Chest (bloc) : il est <b>le même dans toutes les zones</b> et ne sert qu'aux tokens
 *       (l'Ender Chest vanilla n'est pas utilisé dans le FFA, pour que rien ne sorte des zones PvP).
 *       Les modos proposent des échanges contre ces tokens avec les PNJ /npc (interface) ;</li>
 *   <li><b>World FFA</b> : 1 token World par kill, à dépenser dans le shop (/world shop).</li>
 * </ul>
 */
public final class FfaTokens implements Listener {

    public static final String FFA = "ffa";
    public static final String WORLD = "world";
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final int EC_SIZE = 27;

    private final SkyFfaPlugin plugin;
    private final NamespacedKey key;
    private final File file;
    private final YamlConfiguration data;
    /** killer:victim -> dernier kill compté (anti-farm). */
    private final Map<String, Long> lastKill = new HashMap<>();

    /** Holder de l'Ender Chest des tokens. */
    static final class EcHolder implements InventoryHolder {
        Inventory inv;
        int extra;          // tokens au-delà de la capacité de l'inventaire (conservés)
        boolean closed;

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    public FfaTokens(SkyFfaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "token");
        this.file = new File(plugin.getDataFolder(), "ffa-tokens.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    // ------------------------------------------------------------------ objets

    private static Component c(String s) {
        return MM.deserialize("<!italic>" + s);
    }

    public ItemStack token(String kind, int amount) {
        ItemStack it = new ItemStack(Material.NETHER_STAR, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = it.getItemMeta();
        if (WORLD.equals(kind)) {
            meta.displayName(c("<green><bold>Token World"));
            meta.lore(List.of(c("<gray>Gagné en tuant un joueur"), c("<gray>dans le World FFA."), c(""),
                    c("<yellow>À dépenser avec <white>/world shop")));
        } else {
            meta.displayName(c("<gold><bold>Token FFA"));
            meta.lore(List.of(c("<gray>Gagné en tuant un joueur"), c("<gray>dans une zone FFA."), c(""),
                    c("<yellow>Range-le dans un Ender Chest"), c("<yellow>pour ne pas le perdre.")));
        }
        meta.addItemFlags(ItemFlag.values());
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, WORLD.equals(kind) ? WORLD : FFA);
        it.setItemMeta(meta);
        return it;
    }

    /** ffa / world si l'objet est un token, sinon null. */
    public String kindOf(ItemStack it) {
        if (it == null || it.getType() != Material.NETHER_STAR || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    public int count(Player p, String kind) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            if (kind.equals(kindOf(it))) n += it.getAmount();
        }
        return n;
    }

    /** Retire n tokens de l'inventaire. Renvoie false (rien retiré) s'il n'y en a pas assez. */
    public boolean remove(Player p, String kind, int n) {
        if (n <= 0) return true;
        if (count(p, kind) < n) return false;
        PlayerInventory inv = p.getInventory();
        ItemStack[] all = inv.getContents();
        int left = n;
        for (int i = 0; i < all.length && left > 0; i++) {
            if (!kind.equals(kindOf(all[i]))) continue;
            int take = Math.min(left, all[i].getAmount());
            left -= take;
            if (take >= all[i].getAmount()) inv.setItem(i, null);
            else {
                ItemStack rest = all[i].clone();
                rest.setAmount(all[i].getAmount() - take);
                inv.setItem(i, rest);
            }
        }
        p.updateInventory();
        return true;
    }

    /** Donne n tokens (le surplus tombe aux pieds si l'inventaire est plein). */
    public void give(Player p, String kind, int n) {
        int left = Math.max(0, n);
        while (left > 0) {
            int a = Math.min(64, left);
            left -= a;
            giveBack(p, token(kind, a));
        }
    }

    private void giveBack(Player p, ItemStack it) {
        Map<Integer, ItemStack> rest = p.getInventory().addItem(it);
        for (ItemStack r : rest.values()) p.getWorld().dropItemNaturally(p.getLocation(), r);
    }

    // ------------------------------------------------------------------ kills

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim) || !killer.isOnline()) return;
        World w = victim.getWorld();
        if (!w.equals(killer.getWorld())) return;

        String kind;
        int amount;
        if (plugin.ffa().isFfa(w)) {
            kind = FFA;
            amount = Math.max(0, plugin.getConfig().getInt("tokens.per-kill", 1));
        } else if (plugin.worldFfa().isWorld(w)) {
            kind = WORLD;
            amount = Math.max(0, plugin.getConfig().getInt("tokens.world-per-kill", 1));
        } else {
            return;
        }
        if (amount == 0) return;

        // anti-farm : tuer toujours le même joueur à la chaîne ne rapporte rien pendant un moment
        long cd = Math.max(0, plugin.getConfig().getLong("tokens.same-victim-cooldown-seconds", 60)) * 1000L;
        String pair = killer.getUniqueId() + ":" + victim.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = lastKill.get(pair);
        if (cd > 0 && last != null && now - last < cd) {
            killer.sendMessage(plugin.message("token-farm"));
            return;
        }
        lastKill.put(pair, now);
        if (lastKill.size() > 500) lastKill.values().removeIf(t -> now - t > 3_600_000L);

        give(killer, kind, amount);
        killer.sendMessage(plugin.message(WORLD.equals(kind) ? "token-got-world" : "token-got",
                "%amount%", String.valueOf(amount)));
    }

    // ------------------------------------------------------------------ Ender Chest des tokens

    /** Tokens FFA rangés dans l'Ender Chest du joueur. */
    public int stored(UUID id) {
        return Math.max(0, data.getInt("ec." + id, 0));
    }

    public void setStored(UUID id, int n) {
        data.set("ec." + id, n <= 0 ? null : n);
        try {
            plugin.getDataFolder().mkdirs();
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Impossible d'écrire ffa-tokens.yml : " + ex.getMessage());
        }
    }

    /** Clic droit sur un Ender Chest dans une zone FFA : on ouvre l'Ender Chest des tokens (jamais celui de vanilla). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        if (b == null || b.getType() != Material.ENDER_CHEST) return;
        Player p = e.getPlayer();
        World w = p.getWorld();
        boolean zone = plugin.ffa().isFfa(w);
        boolean worldFfa = plugin.worldFfa().isWorld(w);
        if (!zone && !worldFfa) return;   // ailleurs : Ender Chest vanilla inchangé

        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (worldFfa) {
            p.sendMessage(plugin.message("ec-world"));
            return;
        }
        openEc(p);
    }

    public void openEc(Player p) {
        EcHolder h = new EcHolder();
        h.inv = Bukkit.createInventory(h, EC_SIZE, MM.deserialize("<gold><bold>Ender Chest</bold> <gray>- Tokens FFA"));
        int left = stored(p.getUniqueId());
        for (int i = 0; i < EC_SIZE && left > 0; i++) {
            int a = Math.min(64, left);
            h.inv.setItem(i, token(FFA, a));
            left -= a;
        }
        h.extra = left;
        p.openInventory(h.inv);
    }

    /** Remet au joueur tout ce qui n'est pas un token FFA. Renvoie le nombre de tokens FFA dans le coffre. */
    private int sanitize(EcHolder h, Player p) {
        int total = 0;
        ItemStack[] all = h.inv.getContents();
        for (int i = 0; i < all.length; i++) {
            ItemStack it = all[i];
            if (it == null || it.getType().isAir()) continue;
            if (FFA.equals(kindOf(it))) {
                total += it.getAmount();
            } else {
                h.inv.setItem(i, null);
                giveBack(p, it);
            }
        }
        return total;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof EcHolder h) || !(e.getWhoClicked() instanceof Player p)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!h.closed && p.isOnline()) sanitize(h, p);
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof EcHolder h) || !(e.getWhoClicked() instanceof Player p)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!h.closed && p.isOnline()) sanitize(h, p);
        });
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof EcHolder h) || !(e.getPlayer() instanceof Player p)) return;
        if (h.closed) return;
        h.closed = true;
        int total = sanitize(h, p);
        h.inv.clear();
        setStored(p.getUniqueId(), total + h.extra);
        p.sendMessage(plugin.message("ec-saved", "%amount%", String.valueOf(total + h.extra)));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // la fermeture de l'inventaire à la déconnexion enregistre l'Ender Chest (onClose) ; on nettoie juste l'anti-farm
        String id = e.getPlayer().getUniqueId().toString();
        lastKill.keySet().removeIf(k -> k.startsWith(id));
    }

    /** À l'arrêt du plugin : les Ender Chests ouverts sont fermés (donc enregistrés). */
    public void closeAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof EcHolder) p.closeInventory();
        }
    }
}
