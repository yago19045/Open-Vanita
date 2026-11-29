package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.NumberSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's AutoReconnect: the disconnect screen gets a Reconnect button and an AutoReconnect button with the countdown
 * (MixinDisconnectedScreen); while this is on, it joins the last server again once Delay is up. AutoLog turns it off.
 */
@AutoService(Module.class)
public class AutoReconnect extends Module {
    public final NumberSetting delay = num("Delay", "Time before joining again", 1.0, 60.0, 5.0, 0.5, null, null).withSuffix("s");

    /** The server you were on, kept from the last time you left one. */
    private static ServerData lastServer;

    public AutoReconnect() {
        super("AutoReconnect", "Joins the server again when you get kicked", Category.MISC);
        drawn.set(false);
    }

    public static AutoReconnect get() {
        return Manager.MODULE.get(AutoReconnect.class);
    }

    /** MixinMinecraft, when you leave a world. */
    public static void remember(ServerData server) {
        if (server != null) lastServer = server;
    }

    public static boolean canReconnect() {
        return lastServer != null;
    }

    public static void reconnect() {
        ServerData server = lastServer;
        if (server == null) return;
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), MC, ServerAddress.parseString(server.ip), server, false, null);
    }
}
