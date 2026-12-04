package fr.skyhub;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import fr.skyhub.hardcore.DataManager;
import fr.skyhub.event.EventCommand;
import fr.skyhub.event.EventModule;
import fr.skyhub.jump.JumpCommand;
import fr.skyhub.jump.JumpModule;
import fr.skyhub.menu.MenuModule;
import fr.skyhub.hardcore.GuiListener;
import fr.skyhub.hardcore.HardcoreCommand;
import fr.skyhub.hardcore.PlayerListener;
import fr.skyhub.hardcore.UnbanCommand;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SkyHubPlugin extends JavaPlugin {

    private HubWorld hubWorld;
    private NpcManager npcManager;
    private WorldManager worldManager;
    private EventModule event;
    private LobbyWarmup lobbyWarmup;
    private JumpModule jump;
    private MenuModule menu;
    private LocationStore locations;
    private DataManager hardcoreData;
    private final Set<UUID> awaiting = ConcurrentHashMap.newKeySet();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // Ajoute automatiquement les nouvelles options à un ancien config.yml
        // Migration : le mob / monde « One Block » est remplacé par « Event » (on garde la position du mob)
        if (getConfig().isSet("npcs.oneblock")) {
            if (!getConfig().isSet("npcs.event.location")) {
                for (String k : new String[]{"x", "y", "z", "yaw", "pitch"}) {
                    if (getConfig().isSet("npcs.oneblock.location." + k)) {
                        getConfig().set("npcs.event.location." + k, getConfig().get("npcs.oneblock.location." + k));
                    }
                }
            }
            getConfig().set("npcs.oneblock", null);
        }
        getConfig().options().copyDefaults(true);

        // Migration : le mob / titre Hardcore doit être en rouge FONCÉ (dark_red), pas en rouge
        String g = getConfig().getString("npcs.hardcore.glow-color", "dark_red");
        if (g.equalsIgnoreCase("red")) getConfig().set("npcs.hardcore.glow-color", "dark_red");
        for (String key : new String[]{"npcs.hardcore.name", "npcs.hardcore.title"}) {
            String v = getConfig().getString(key);
            if (v != null && v.contains("<red>")) getConfig().set(key, v.replace("<red>", "<dark_red>"));
        }
        saveConfig();

        locations = new LocationStore(this);

        hubWorld = new HubWorld(this);
        hubWorld.load();

        worldManager = new WorldManager(this, hubWorld);
        worldManager.loadSaved();

        npcManager = new NpcManager(this, hubWorld);
        npcManager.spawnAll();
        npcManager.startCountTask();

        var pm = getServer().getPluginManager();
        pm.registerEvents(new JoinListener(this, hubWorld), this);
        pm.registerEvents(new LobbyProtectionListener(this, hubWorld), this);
        pm.registerEvents(new NpcListener(npcManager), this);
        pm.registerEvents(new InventoryManager(this), this);
        pm.registerEvents(new RespawnListener(this), this);
        lobbyWarmup = new LobbyWarmup(this, hubWorld);
        pm.registerEvents(lobbyWarmup, this);

        // Tab par monde + message de mort sans le pseudo d'un tueur invisible
        TabVisibility tab = new TabVisibility(this);
        pm.registerEvents(tab, this);
        tab.start();
        pm.registerEvents(new InvisibleKillListener(this), this);

        // Gamerules indépendantes par monde
        WorldGameRules gameRules = new WorldGameRules(this);
        pm.registerEvents(gameRules, this);
        gameRules.applyAll();

        // Monde Event (monde vide) : spawn + checkpoints
        event = new EventModule(this);
        if (event.enable()) {
            EventCommand eventCommand = new EventCommand(this, event);
            getCommand("event").setExecutor(eventCommand);
            getCommand("event").setTabCompleter(eventCommand);
        } else {
            event = null;
        }

        // Jump infini (plaque de pression en or) + classement
        jump = new JumpModule(this);
        jump.enable();
        JumpCommand jumpCommand = new JumpCommand(this, jump);
        getCommand("jump").setExecutor(jumpCommand);
        getCommand("jump").setTabCompleter(jumpCommand);

        // Menu de modération (/menu) : réglages séparés par monde
        menu = new MenuModule(this);
        menu.enable();

        HubCommand command = new HubCommand(this, hubWorld, npcManager, worldManager);
        getCommand("hub").setExecutor(command);
        getCommand("l").setExecutor(command);
        getCommand("l").setTabCompleter(command);

        // ---- Module Hardcore (actif uniquement dans le monde hardcore) ----
        hardcoreData = new DataManager(this);
        pm.registerEvents(new PlayerListener(this), this);
        pm.registerEvents(new GuiListener(this), this);
        UnbanCommand unban = new UnbanCommand(this);
        getCommand("unban").setExecutor(unban);
        getCommand("unban").setTabCompleter(unban);
        getCommand("hardcore").setExecutor(new HardcoreCommand(this));

        getLogger().info("SkyHub v" + getPluginMeta().getVersion() + " activé.");
    }

    @Override
    public void onDisable() {
        if (jump != null) jump.disable();
        if (hardcoreData != null) hardcoreData.save();
        if (menu != null) menu.disable();
    }

    /** Module /menu (null s'il n'est pas encore démarré). */
    public MenuModule menu() {
        return menu;
    }

    /** /lobby depuis le monde Hardcore : délai sans bouger, interdit en combat. */
    public LobbyWarmup lobbyWarmup() {
        return lobbyWarmup;
    }

    /** Module Event (null si le monde n'a pas pu être créé). */
    public EventModule event() {
        return event;
    }

    public boolean isEventWorld(World w) {
        return event != null && event.isEventWorld(w);
    }

    public HubWorld hub() {
        return hubWorld;
    }

    public DataManager data() {
        return hardcoreData;
    }

    public Set<UUID> awaiting() {
        return awaiting;
    }

    /** Vrai si le monde est le monde hardcore (ou son nether / end : world, world_nether, world_the_end). */
    public boolean isHardcoreWorld(World w) {
        if (w == null) return false;
        String base = getConfig().getString("hardcore.world", "world").toLowerCase(Locale.ROOT);
        String n = w.getName().toLowerCase(Locale.ROOT);
        return n.equals(base) || n.equals(base + "_nether") || n.equals(base + "_the_end");
    }

    public NpcManager npcManager() {
        return npcManager;
    }

    public LocationStore locations() {
        return locations;
    }

    /** Récupère un message de la config (MiniMessage) avec des remplacements clé/valeur. */
    public Component message(String key, String... replacements) {
        String raw = getConfig().getString("messages." + key, "<red>Message manquant : " + key);
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            raw = raw.replace(replacements[i], replacements[i + 1]);
        }
        return MiniMessage.miniMessage().deserialize(raw);
    }
}
