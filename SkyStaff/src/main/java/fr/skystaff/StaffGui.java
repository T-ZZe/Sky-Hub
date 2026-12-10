package fr.skystaff;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Interfaces du staff : liste des têtes de joueurs et confirmation de warn. */
public final class StaffGui implements Listener {

    private static final int PER_PAGE = 45;
    private static final int PREV = 45;
    private static final int REFRESH = 49;
    private static final int NEXT = 53;

    static final class HeadsHolder implements InventoryHolder {
        Inventory inv;
        int page;

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    static final class ConfirmHolder implements InventoryHolder {
        Inventory inv;
        UUID target;
        String targetName;

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    private final SkyStaffPlugin plugin;

    public StaffGui(SkyStaffPlugin plugin) {
        this.plugin = plugin;
    }

    private static ItemStack icon(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(SkyStaffPlugin.mm("<!italic>" + name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(SkyStaffPlugin.mm("<!italic>" + s));
        meta.lore(l);
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    // ------------------------------------------------------------------ liste des joueurs

    public void openHeads(Player staff, int page) {
        List<Player> all = new ArrayList<>(Bukkit.getOnlinePlayers());
        all.sort(Comparator.comparing(p -> p.getName().toLowerCase()));
        int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
        int pg = Math.max(0, Math.min(pages - 1, page));

        HeadsHolder h = new HeadsHolder();
        h.page = pg;
        h.inv = Bukkit.createInventory(h, 54, SkyStaffPlugin.mm("<dark_aqua><bold>Joueurs</bold> <gray>(" + all.size() + ") - page " + (pg + 1) + "/" + pages));
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = pg * PER_PAGE + i;
            if (idx >= all.size()) break;
            Player t = all.get(idx);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(t);
            meta.displayName(SkyStaffPlugin.mm("<!italic><white><bold>" + SkyStaffPlugin.esc(t.getName())));
            List<Component> lore = new ArrayList<>();
            lore.add(SkyStaffPlugin.mm("<!italic><gray>Monde : <white>" + SkyStaffPlugin.esc(t.getWorld().getName())));
            if (plugin.moderation().isFrozen(t)) lore.add(SkyStaffPlugin.mm("<!italic><red>❄ Freeze"));
            if (plugin.moderation().isVanished(t)) lore.add(SkyStaffPlugin.mm("<!italic><gray>Vanish"));
            lore.add(Component.empty());
            lore.add(SkyStaffPlugin.mm("<!italic><yellow>▶ Clic gauche : te téléporter"));
            lore.add(SkyStaffPlugin.mm("<!italic><yellow>▶ Clic droit : voir son inventaire"));
            meta.lore(lore);
            head.setItemMeta(meta);
            h.inv.setItem(i, head);
        }
        if (pg > 0) h.inv.setItem(PREV, icon(Material.ARROW, "<yellow>◀ Page précédente"));
        h.inv.setItem(REFRESH, icon(Material.CLOCK, "<aqua>Actualiser"));
        if (pg < pages - 1) h.inv.setItem(NEXT, icon(Material.ARROW, "<yellow>Page suivante ▶"));
        staff.openInventory(h.inv);
    }

    // ------------------------------------------------------------------ confirmation du warn

    public void openWarnConfirm(Player staff, Player target) {
        ConfirmHolder h = new ConfirmHolder();
        h.target = target.getUniqueId();
        h.targetName = target.getName();
        h.inv = Bukkit.createInventory(h, 27, SkyStaffPlugin.mm("<gold><bold>Warn</bold> <gray>- confirmer ?"));
        ItemStack pane = icon(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) h.inv.setItem(i, pane);
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(target);
        meta.displayName(SkyStaffPlugin.mm("<!italic><white><bold>" + SkyStaffPlugin.esc(target.getName())));
        meta.lore(List.of(SkyStaffPlugin.mm("<!italic><gray>Warns actuels : <white>" + plugin.sanctions().warns(target.getUniqueId()).size()),
                SkyStaffPlugin.mm("<!italic><gray>Raison : <white>" + SkyStaffPlugin.esc(defaultReason()))));
        head.setItemMeta(meta);
        h.inv.setItem(13, head);
        h.inv.setItem(11, icon(Material.LIME_CONCRETE, "<green><bold>✔ Confirmer le warn", "<gray>Avertit " + SkyStaffPlugin.esc(target.getName())));
        h.inv.setItem(15, icon(Material.RED_CONCRETE, "<red><bold>✘ Annuler"));
        staff.openInventory(h.inv);
    }

    private String defaultReason() {
        return plugin.getConfig().getString("warn-reason", "Comportement inapproprié");
    }

    /** Applique un warn et prévient le joueur et le staff. */
    public void applyWarn(String by, UUID id, String name, String reason) {
        int n = plugin.sanctions().warn(id, by, reason);
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            online.sendMessage(SkyStaffPlugin.mm("<red><bold>⚠ Avertissement</bold> <gray>(" + n + ")<newline><gray>Raison : <white>"
                    + SkyStaffPlugin.esc(reason)));
            online.sendTitle("§c§l⚠ WARN", "§7" + reason, 5, 60, 10);
        }
        plugin.notifyStaff("<yellow>" + SkyStaffPlugin.esc(by) + "</yellow> a warn <white>" + SkyStaffPlugin.esc(name)
                + "</white> <gray>(" + n + ") : " + SkyStaffPlugin.esc(reason));
    }

    // ------------------------------------------------------------------ clics

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getView().getTopInventory().getHolder();
        if (h instanceof HeadsHolder || h instanceof ConfirmHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!(e.getWhoClicked() instanceof Player staff)) return;
        if (holder instanceof HeadsHolder h) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            int slot = e.getSlot();
            if (slot == PREV) openHeads(staff, h.page - 1);
            else if (slot == NEXT) openHeads(staff, h.page + 1);
            else if (slot == REFRESH) openHeads(staff, h.page);
            else if (slot >= 0 && slot < PER_PAGE) {
                ItemStack it = e.getCurrentItem();
                if (it == null || !(it.getItemMeta() instanceof SkullMeta sm) || sm.getOwningPlayer() == null) return;
                Player target = Bukkit.getPlayer(sm.getOwningPlayer().getUniqueId());
                if (target == null) {
                    staff.sendMessage(SkyStaffPlugin.mm("<red>Ce joueur n'est plus connecté."));
                    openHeads(staff, h.page);
                    return;
                }
                Roles.Action need = e.isRightClick() ? Roles.Action.INVSEE : Roles.Action.TP;
                if (!plugin.roles().can(staff, need)) {
                    staff.sendMessage(SkyStaffPlugin.mm("<red>Ton grade ne te permet pas ça."));
                    return;
                }
                if (e.isRightClick()) {
                    staff.closeInventory();
                    Bukkit.getScheduler().runTask(plugin, () -> staff.openInventory(target.getInventory()));
                } else {
                    staff.closeInventory();
                    staff.teleportAsync(target.getLocation());
                    staff.sendMessage(SkyStaffPlugin.mm("<green>Téléporté vers <white>" + SkyStaffPlugin.esc(target.getName())));
                }
            }
        } else if (holder instanceof ConfirmHolder h) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            if (e.getSlot() == 11) {
                staff.closeInventory();
                if (!plugin.roles().can(staff, Roles.Action.WARN)
                        || !plugin.roles().canPunish(staff, Bukkit.getOfflinePlayer(h.target))) {
                    staff.sendMessage(SkyStaffPlugin.mm("<red>Tu ne peux pas warn ce joueur."));
                    return;
                }
                applyWarn(staff.getName(), h.target, h.targetName, defaultReason());
            } else if (e.getSlot() == 15) {
                staff.closeInventory();
                staff.sendMessage(SkyStaffPlugin.mm("<gray>Warn annulé."));
            }
        }
    }
}
