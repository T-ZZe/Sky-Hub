package fr.skyhub.hardcore;

import fr.skyhub.SkyHubPlugin;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Primes du Hardcore.
 * <ul>
 *   <li>/bounty : liste des joueurs connectés (têtes). Clic sur une tête : on voit la récompense
 *       (ou, pour LA personne autorisée à poser des primes, on la définit en posant des objets dans le coffre) ;</li>
 *   <li>la récompense va à celui qui tue le joueur dans le monde Hardcore ;</li>
 *   <li>une seule personne peut poser des primes : /bounty setter &lt;pseudo&gt; (admin).</li>
 * </ul>
 * Données dans plugins/SkyHub/hardcore-bounties.yml.
 */
public final class BountyManager implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final SkyHubPlugin plugin;
    private final File file;
    private final Map<UUID, List<ItemStack>> bounties = new LinkedHashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    /** Primes en cours de modification (retirées le temps de l'édition pour éviter toute duplication). */
    private final Map<UUID, UUID> editing = new HashMap<>();
    private UUID setter;
    private String setterName = "";

    private static final class ListHolder implements InventoryHolder {
        final Map<Integer, UUID> slots = new HashMap<>();
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class RewardHolder implements InventoryHolder {
        final UUID target;
        final String targetName;
        final boolean edit;
        Inventory inv;

        RewardHolder(UUID target, String targetName, boolean edit) {
            this.target = target;
            this.targetName = targetName;
            this.edit = edit;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    public BountyManager(SkyHubPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "hardcore-bounties.yml");
        load();
    }

    // ------------------------------------------------------------------ données

    private void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        String s = y.getString("setter");
        if (s != null) {
            try {
                setter = UUID.fromString(s);
            } catch (IllegalArgumentException ignored) {
                setter = null;
            }
        }
        setterName = y.getString("setter-name", "");
        ConfigurationSection sec = y.getConfigurationSection("bounties");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            try {
                UUID u = UUID.fromString(id);
                List<ItemStack> items = new ArrayList<>();
                for (Object o : sec.getList(id + ".items", List.of())) if (o instanceof ItemStack it) items.add(it);
                if (!items.isEmpty()) {
                    bounties.put(u, items);
                    names.put(u, sec.getString(id + ".name", "?"));
                }
            } catch (IllegalArgumentException ignored) {
                // identifiant invalide : ignoré
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        if (setter != null) {
            y.set("setter", setter.toString());
            y.set("setter-name", setterName);
        }
        for (Map.Entry<UUID, List<ItemStack>> en : bounties.entrySet()) {
            y.set("bounties." + en.getKey() + ".name", names.getOrDefault(en.getKey(), "?"));
            y.set("bounties." + en.getKey() + ".items", en.getValue());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder hardcore-bounties.yml : " + e.getMessage());
        }
    }

    public boolean isSetter(Player p) {
        return setter != null && setter.equals(p.getUniqueId());
    }

    public void setSetter(OfflinePlayer p) {
        setter = p.getUniqueId();
        setterName = p.getName() == null ? "?" : p.getName();
        save();
    }

    public void clearSetter() {
        setter = null;
        setterName = "";
        save();
    }

    public String setterName() {
        return setter == null ? "" : setterName;
    }

    private static int amount(List<ItemStack> items) {
        int n = 0;
        for (ItemStack it : items) n += it.getAmount();
        return n;
    }

    /** Lignes « pseudo : N objet(s) » de toutes les primes (pour /bounty list). */
    public List<String> describeAll() {
        List<String> out = new ArrayList<>();
        for (Map.Entry<UUID, List<ItemStack>> en : bounties.entrySet()) {
            out.add(names.getOrDefault(en.getKey(), "?") + "|" + amount(en.getValue()));
        }
        return out;
    }

    /** Retire la prime d'un joueur et rend les objets à celui qui exécute la commande. */
    public boolean removeTo(OfflinePlayer target, Player to) {
        List<ItemStack> items = bounties.remove(target.getUniqueId());
        if (items == null) return false;
        save();
        give(to, items);
        return true;
    }

    private static void give(Player p, List<ItemStack> items) {
        for (ItemStack it : items) {
            for (ItemStack left : p.getInventory().addItem(it.clone()).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        }
    }

    // ------------------------------------------------------------------ menus

    /** /bounty : têtes de tous les joueurs connectés. */
    public void openList(Player viewer) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        int shown = Math.min(54, online.size());
        int size = Math.max(9, ((shown + 8) / 9) * 9);
        ListHolder holder = new ListHolder();
        holder.inv = Bukkit.createInventory(holder, size, MM.deserialize("<red><bold>Primes Hardcore"));
        boolean canSet = isSetter(viewer);
        for (int i = 0; i < shown; i++) {
            Player t = online.get(i);
            List<ItemStack> b = bounties.get(t.getUniqueId());
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(t);
            meta.displayName(MM.deserialize("<!italic><yellow>" + t.getName()));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            lore.add(MM.deserialize(b == null ? "<!italic><gray>Aucune prime"
                    : "<!italic><gold>Prime : <white>" + amount(b) + " objet(s)"));
            lore.add(MM.deserialize(canSet ? "<!italic><green>Clic : définir / modifier la prime"
                    : "<!italic><green>Clic : voir la prime"));
            meta.lore(lore);
            head.setItemMeta(meta);
            holder.inv.setItem(i, head);
            holder.slots.put(i, t.getUniqueId());
        }
        viewer.openInventory(holder.inv);
    }

    private void openReward(Player viewer, UUID target) {
        String name = names.getOrDefault(target, null);
        Player online = Bukkit.getPlayer(target);
        if (online != null) name = online.getName();
        if (name == null) name = "?";
        boolean edit = isSetter(viewer);
        List<ItemStack> items = bounties.get(target);
        if (!edit && (items == null || items.isEmpty())) {
            viewer.closeInventory();
            viewer.sendMessage(plugin.message("bounty-none", "%player%", name));
            return;
        }
        if (edit && editing.containsKey(target)) {
            viewer.sendMessage(plugin.message("bounty-busy"));
            return;
        }
        RewardHolder holder = new RewardHolder(target, name, edit);
        holder.inv = Bukkit.createInventory(holder, 27, MM.deserialize(edit
                ? "<gold><bold>Prime sur " + name + " <gray>(pose les objets)"
                : "<gold><bold>Prime sur " + name));
        if (items != null) {
            for (ItemStack it : items) holder.inv.addItem(it.clone());
        }
        if (edit) {
            // la prime est retirée le temps de l'édition (rendue à la fermeture avec le contenu du coffre)
            bounties.remove(target);
            names.put(target, name);
            editing.put(target, viewer.getUniqueId());
            save();
        }
        viewer.openInventory(holder.inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top.getHolder() instanceof ListHolder lh) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != top) return;
            UUID target = lh.slots.get(e.getSlot());
            if (target == null) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) openReward(p, target);
            });
        } else if (top.getHolder() instanceof RewardHolder rh && !rh.edit) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getView().getTopInventory().getHolder();
        if (h instanceof ListHolder || (h instanceof RewardHolder rh && !rh.edit)) e.setCancelled(true);
    }

    /** Fermeture du coffre d'édition : son contenu devient la prime (vide = plus de prime). */
    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof RewardHolder rh) || !rh.edit) return;
        editing.remove(rh.target);
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : e.getInventory().getContents()) {
            if (it != null && !it.getType().isAir()) items.add(it.clone());
        }
        Player p = e.getPlayer() instanceof Player pl ? pl : null;
        if (items.isEmpty()) {
            bounties.remove(rh.target);
            save();
            if (p != null) p.sendMessage(plugin.message("bounty-cleared", "%player%", rh.targetName));
            return;
        }
        bounties.put(rh.target, items);
        names.put(rh.target, rh.targetName);
        save();
        if (p != null) {
            p.sendMessage(plugin.message("bounty-saved", "%player%", rh.targetName, "%count%", String.valueOf(amount(items))));
        }
    }

    // ------------------------------------------------------------------ paiement

    /** Mort dans le monde Hardcore tué par un joueur : le tueur gagne la prime. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (!plugin.isHardcoreWorld(victim.getWorld())) return;
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        List<ItemStack> items = bounties.remove(victim.getUniqueId());
        if (items == null || items.isEmpty()) return;
        save();
        give(killer, items);
        boolean hidden = killer.isInvisible() || killer.hasPotionEffect(PotionEffectType.INVISIBILITY);
        Bukkit.broadcast(plugin.message("bounty-claimed", "%killer%", hidden ? "Un joueur invisible" : killer.getName(),
                "%victim%", victim.getName(), "%count%", String.valueOf(amount(items))));
    }
}
