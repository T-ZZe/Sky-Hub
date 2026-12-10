package fr.skyffa.token;

import fr.skyffa.SkyFfaPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Shop du World FFA (/world shop) : on y dépense ses <b>tokens World</b> (gagnés en tuant des joueurs dans
 * le World FFA). Les modos choisissent ce qui est en vente :
 * {@code /world shop add <prix>} (objet en main), {@code /world shop remove <n>}, {@code /world shop list}.
 * Données : world-shop.yml.
 */
public final class WorldShop implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    public static final int MAX_OFFERS = 45;
    private static final int INFO_SLOT = 49;

    private record Offer(ItemStack item, int price) {
    }

    static final class ShopHolder implements InventoryHolder {
        Inventory inv;

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    private final SkyFfaPlugin plugin;
    private final FfaTokens tokens;
    private final File file;
    private final List<Offer> offers = new ArrayList<>();

    public WorldShop(SkyFfaPlugin plugin, FfaTokens tokens) {
        this.plugin = plugin;
        this.tokens = tokens;
        this.file = new File(plugin.getDataFolder(), "world-shop.yml");
        load();
    }

    private static Component c(String s) {
        return MM.deserialize("<!italic>" + s);
    }

    // ------------------------------------------------------------------ données

    private void load() {
        offers.clear();
        if (!file.isFile()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (Map<?, ?> m : y.getMapList("offers")) {
            try {
                ItemStack it = ItemStack.deserializeBytes(Base64.getDecoder().decode(String.valueOf(m.get("item"))));
                int price = Integer.parseInt(String.valueOf(m.get("price")));
                if (price > 0) offers.add(new Offer(it, price));
            } catch (Exception ex) {
                plugin.getLogger().warning("Offre du shop illisible, ignorée : " + ex.getMessage());
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Offer o : offers) {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("item", Base64.getEncoder().encodeToString(o.item().serializeAsBytes()));
            m.put("price", o.price());
            list.add(m);
        }
        y.set("offers", list);
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Impossible d'écrire world-shop.yml : " + ex.getMessage());
        }
    }

    /** Ajoute l'objet en vente. Renvoie false si le shop est plein. */
    public boolean add(ItemStack item, int price) {
        if (offers.size() >= MAX_OFFERS) return false;
        offers.add(new Offer(item.clone(), price));
        save();
        return true;
    }

    /** Retire l'offre n (1 = première). */
    public boolean remove(int n) {
        if (n < 1 || n > offers.size()) return false;
        offers.remove(n - 1);
        save();
        return true;
    }

    public List<String> describe() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < offers.size(); i++) {
            ItemStack it = offers.get(i).item();
            out.add("<yellow>" + (i + 1) + ".</yellow> <white>" + it.getAmount() + "x "
                    + it.getType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')
                    + "</white> <gray>-</gray> <green>" + offers.get(i).price() + " token(s)");
        }
        return out;
    }

    // ------------------------------------------------------------------ interface

    public void open(Player p) {
        ShopHolder h = new ShopHolder();
        h.inv = Bukkit.createInventory(h, 54, MM.deserialize("<green><bold>World Shop</bold> <gray>- Tokens World"));
        render(h, p);
        p.openInventory(h.inv);
    }

    private void render(ShopHolder h, Player p) {
        Inventory inv = h.inv;
        inv.clear();
        int have = tokens.count(p, FfaTokens.WORLD);
        for (int i = 0; i < offers.size() && i < MAX_OFFERS; i++) {
            Offer o = offers.get(i);
            ItemStack show = o.item().clone();
            ItemMeta meta = show.getItemMeta();
            List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.empty());
            lore.add(c("<gray>Prix : <green>" + o.price() + " token(s) World"));
            lore.add(have >= o.price() ? c("<yellow>▶ Clique pour acheter") : c("<red>Pas assez de tokens"));
            meta.lore(lore);
            show.setItemMeta(meta);
            inv.setItem(i, show);
        }
        ItemStack info = new ItemStack(Material.NETHER_STAR);
        ItemMeta im = info.getItemMeta();
        im.displayName(c("<green><bold>Tes tokens World : <white>" + have));
        im.lore(List.of(c("<gray>Gagne-en 1 à chaque kill"), c("<gray>dans le World FFA.")));
        info.setItemMeta(im);
        inv.setItem(INFO_SLOT, info);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof ShopHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof ShopHolder h) || !(e.getWhoClicked() instanceof Player p)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();
        if (slot < 0 || slot >= offers.size() || slot >= MAX_OFFERS) return;

        Offer o = offers.get(slot);
        if (!tokens.remove(p, FfaTokens.WORLD, o.price())) {
            p.sendMessage(plugin.message("shop-not-enough", "%price%", String.valueOf(o.price())));
            return;
        }
        Map<Integer, ItemStack> rest = p.getInventory().addItem(o.item().clone());
        for (ItemStack r : rest.values()) p.getWorld().dropItemNaturally(p.getLocation(), r);
        p.sendMessage(plugin.message("shop-bought", "%price%", String.valueOf(o.price())));
        render(h, p);
    }
}
