package vanita.client.impl.management;

import lombok.Getter;
import vanita.client.impl.color.AccentColor;
import vanita.client.impl.management.managers.*;
import vanita.client.impl.theme.ClientThemeStore;

public class Manager {

    public static ModuleManager MODULE;
    public static CommandManager COMMAND;
    public static ConfigManager CONFIG;
    public static KeybindManager KEYBIND;
    public static ClientFontManager FONT;
    public static FriendManager FRIEND;
    public static AltManager ALT;
    public static WaypointManager WAYPOINT;
    public static KitManager KIT;

    @Getter
    private static volatile boolean initialized = false;

    private Manager() {
    }

    public static synchronized void init() {
        if (initialized) return;

        MODULE = new ModuleManager();
        COMMAND = new CommandManager();
        CONFIG = new ConfigManager();
        KEYBIND = new KeybindManager();
        FONT = new ClientFontManager();
        FRIEND = new FriendManager();
        ALT = new AltManager();
        WAYPOINT = new WaypointManager();
        KIT = new KitManager();

        AccentColor.load();
        ClientThemeStore.init();
        FRIEND.load();
        ALT.load();
        WAYPOINT.load();
        KIT.load();

        MODULE.initialize();
        COMMAND.initialize();
        CONFIG.load();
        CONFIG.registerLifecycle();
        vanita.client.impl.util.combat.PopTracker.init();
        KEYBIND.initialize();
        UpdateNotifier.init();

        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK
                .register(client -> FONT.releaseRetiredResources());

        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING
                .register(client -> {
                    FONT.close();
                    AccentColor.save();
                });

        initialized = true;
    }
}
