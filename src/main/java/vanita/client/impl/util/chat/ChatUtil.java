package vanita.client.impl.util.chat;

import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import vanita.client.EntryPoint;
import vanita.client.impl.modules.categories.client.Notification;
import vanita.client.mixin.ChatComponentAccessor;

import java.awt.Color;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ChatUtil {
    private static final Color DEFAULT_PREFIX = new Color(163, 135, 255);

    /** True while the client adds its own line to the chat (DiscordNotifs IgnoreVanita). */
    private static boolean sending;
    /** The last message sent under each key of {@link #sendReplacing}. Client thread. */
    private static final Map<String, GuiMessage> REPLACEABLE = new HashMap<>();

    public static boolean sending() {
        return sending;
    }

    public static void sendMessage(String message) {
        sendSilentMessage(Component.literal(message));
    }

    public static void sendSilentMessage(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            sending = true;
            try {
                mc.gui.hud.getChat().addClientSystemMessage(message);
            } finally {
                sending = false;
            }
        }
    }

    /** Sends {@code message} in place of the last one sent with the same key, so repeats do not pile up. */
    public static void sendReplacing(String key, Component message) {
        Minecraft mc = Minecraft.getInstance();
        // No game yet (a module enabling itself while the client loads, or a unit test): nothing to show it in.
        if (mc == null || mc.player == null) return;
        ChatComponentAccessor chat = (ChatComponentAccessor) mc.gui.hud.getChat();
        List<GuiMessage> all = chat.vanita$allMessages();
        GuiMessage old = REPLACEABLE.remove(key);
        if (old != null && all.removeIf(m -> m == old)) chat.vanita$refreshTrimmedMessages();
        GuiMessage before = all.isEmpty() ? null : all.get(0);
        sendSilentMessage(message);
        // BetterChat may drop or rewrite it: only a message that really went in is taken out next time.
        if (!all.isEmpty() && all.get(0) != before) REPLACEABLE.put(key, all.get(0));
    }

    /** "[Vanita] " in the Notification prefix color. */
    public static MutableComponent prefix() {
        Notification notification = Notification.getInstance();
        Color color = notification != null ? notification.prefixColor.get() : DEFAULT_PREFIX;
        return Component.literal("[" + EntryPoint.name() + "] ").withStyle(Style.EMPTY.withColor(color.getRGB() & 0xFFFFFF));
    }

    public static void sendMessagePrefixID(String message, int id) {
        sendMessage(message);
    }

    public static void sendMessagePrefixID(String message) {
        sendMessage(message);
    }

    public static void sendInfo(String message) {
        sendSilentMessage(prefix().append(Component.literal(message).withStyle(ChatFormatting.WHITE)));
    }

    /** An info line that takes the place of the last one sent with the same key. */
    public static void sendInfo(String key, String message) {
        sendReplacing(key, prefix().append(Component.literal(message).withStyle(ChatFormatting.WHITE)));
    }

    public static void sendError(String message) {
        sendSilentMessage(prefix().append(Component.literal(message).withStyle(ChatFormatting.RED)));
    }

    public static void senderrror(String message) {
        sendError(message);
    }
}
