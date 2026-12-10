package fr.skyffa.token;

import fr.skyffa.SkyFfaPlugin;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /world shop : ouvre le shop (dans le World FFA).
 * Admin : /world shop add &lt;prix&gt; (objet en main) | /world shop remove &lt;n&gt; | /world shop list.
 */
public final class WorldCommand implements CommandExecutor, TabCompleter {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String STAFF = "skyhub.admin";

    private final SkyFfaPlugin plugin;
    private final WorldShop shop;

    public WorldCommand(SkyFfaPlugin plugin, WorldShop shop) {
        this.plugin = plugin;
        this.shop = shop;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(plugin.message("players-only"));
            return true;
        }
        if (args.length == 0 || !args[0].equalsIgnoreCase("shop")) {
            p.sendMessage(plugin.message("shop-usage"));
            return true;
        }
        boolean staff = p.hasPermission(STAFF);
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "";

        if (sub.isEmpty()) {
            if (!plugin.worldFfa().isWorld(p.getWorld()) && !staff) {
                p.sendMessage(plugin.message("shop-only-world"));
                return true;
            }
            shop.open(p);
            return true;
        }
        if (!staff) {
            p.sendMessage(plugin.message("no-permission"));
            return true;
        }
        switch (sub) {
            case "add" -> {
                int price;
                try {
                    price = args.length >= 3 ? Integer.parseInt(args[2]) : 0;
                } catch (NumberFormatException ex) {
                    price = 0;
                }
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (price < 1 || hand.getType().isAir()) {
                    p.sendMessage(plugin.message("shop-add-usage"));
                    return true;
                }
                if (!shop.add(hand, price)) {
                    p.sendMessage(plugin.message("shop-full", "%max%", String.valueOf(WorldShop.MAX_OFFERS)));
                    return true;
                }
                p.sendMessage(plugin.message("shop-added", "%price%", String.valueOf(price)));
            }
            case "remove" -> {
                int n;
                try {
                    n = args.length >= 3 ? Integer.parseInt(args[2]) : 0;
                } catch (NumberFormatException ex) {
                    n = 0;
                }
                p.sendMessage(plugin.message(shop.remove(n) ? "shop-removed" : "shop-remove-usage"));
            }
            case "list" -> {
                List<String> lines = shop.describe();
                if (lines.isEmpty()) {
                    p.sendMessage(plugin.message("shop-empty"));
                } else {
                    for (String l : lines) p.sendMessage(MM.deserialize(l));
                }
            }
            default -> p.sendMessage(plugin.message("shop-usage"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.add("shop");
        } else if (args.length == 2 && sender.hasPermission(STAFF)) {
            out.addAll(List.of("add", "remove", "list"));
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.startsWith(prefix));
        return out;
    }
}
