package fr.skystaff;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** SkyStaff : mode staff, freeze, vanish, warn avec confirmation, commandes de modération. */
public final class SkyStaffPlugin extends JavaPlugin {

    public static final String PERM = "skystaff.use";
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Roles roles;
    private Sanctions sanctions;
    private Moderation moderation;
    private StaffMode staffMode;
    private StaffGui gui;

    @Override
    public void onEnable() {
        roles = new Roles(this);
        sanctions = new Sanctions(this);
        moderation = new Moderation(this);
        gui = new StaffGui(this);
        staffMode = new StaffMode(this);

        var pm = getServer().getPluginManager();
        pm.registerEvents(moderation, this);
        pm.registerEvents(new OpGuard(), this);
        pm.registerEvents(gui, this);
        pm.registerEvents(staffMode, this);
        moderation.start();

        ModCommands cmds = new ModCommands(this);
        for (String name : new String[]{"staff", "freeze", "vanish", "warn", "warns", "clearwarns", "mute",
                "unmute", "kick", "ban", "pardon", "invsee"}) {
            getCommand(name).setExecutor(cmds);
            getCommand(name).setTabCompleter(cmds);
        }
        PermCommand perm = new PermCommand(this);
        getCommand("perm").setExecutor(perm);
        getCommand("perm").setTabCompleter(perm);
        getLogger().info("SkyStaff v" + getPluginMeta().getVersion() + " activé.");
    }

    @Override
    public void onDisable() {
        if (staffMode != null) staffMode.disableAll();
        if (moderation != null) moderation.stop();
    }

    public Roles roles() {
        return roles;
    }

    public Sanctions sanctions() {
        return sanctions;
    }

    public Moderation moderation() {
        return moderation;
    }

    public StaffMode staffMode() {
        return staffMode;
    }

    public StaffGui gui() {
        return gui;
    }

    public static Component mm(String s) {
        return MM.deserialize(s);
    }

    /** Échappe les balises MiniMessage d'un texte saisi par un joueur. */
    public static String esc(String s) {
        return MM.escapeTags(s);
    }

    /** Message à tous les modérateurs connectés. */
    public void notifyStaff(String miniMessage) {
        Component c = mm("<dark_gray>[<red>Staff</red>]</dark_gray> " + miniMessage);
        for (var p : Bukkit.getOnlinePlayers()) {
            if (roles.isStaff(p)) p.sendMessage(c);
        }
        getLogger().info(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c));
    }
}
