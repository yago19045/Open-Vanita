package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundPlayer;

import java.awt.Color;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Chat tweaks: timestamps, a sound and a colour when someone says your name, new lines sliding in, a suffix on what
 * you send, a longer history and a chat that survives changing servers. MixinChatComponent does the hooking.
 */
@AutoService(Module.class)
public class BetterChat extends Module {
    public static BetterChat INSTANCE;

    public enum Format {
        Hours("HH"), Minutes("HH:mm"), Seconds("HH:mm:ss");

        private final String pattern;

        Format(String pattern) {
            this.pattern = pattern;
        }
    }

    public enum Type {
        Vertical, Horizontal, Both, Bounce, None
    }

    /** Lines kept with LongChatHistory; vanilla keeps 100. */
    public static final int LONG_HISTORY = 1000;
    /** How long a line takes to slide in at Speed 1. */
    private static final float SLIDE_MS = 300f;
    private static final Pattern NUMBER = Pattern.compile("^\\d+$");

    public final BooleanSetting timestamps = bool("Timestamps", "Puts the time in front of chat messages", false);
    public final BooleanSetting onlyServer = bool("OnlyServer", "Only on server and system messages, not on what players say", true).in(timestamps);
    public final EnumSetting<Format> format = enm("Format", "How much of the time is shown", Format.Minutes).in(timestamps);
    public final ColorSetting textColor = color("TextColor", "Colour of the time", new Color(-1, true), false).shade(Shade.PALE).in(timestamps);
    public final ColorSetting bracketsColor = color("BracketsColor", "Colour of the brackets", new Color(-8355712, true), false).shade(Shade.MUTED).in(timestamps);
    public final BooleanSetting rainbow = bool("Rainbow", "Runs the timestamp through the colours", false).in(timestamps);
    public final NumberSetting rainbowAmount = num("RainbowAmount", "How much the colour changes from one letter to the next", rainbow::get, 1, 100, 10, 1, null, null).in(timestamps);
    public final StringSetting leftBracket = str("LeftBracket", "Written before the time", "<").in(timestamps);
    public final StringSetting rightBracket = str("RightBracket", "Written after the time", ">").in(timestamps);

    public final BooleanSetting mentionSound = bool("MentionSound", "Plays a sound when someone says your name", false);
    public final SoundSetting sound = register(new SoundSetting("Sound", "The sound played on a mention", "OriginalSounds/playerping")).in(mentionSound);
    public final NumberSetting volume = num("Volume", "How loud the sound plays", 0, 100, 100, 1, null, null).withSuffix("%").in(mentionSound);

    public final BooleanSetting animation = bool("Animation", "New chat lines slide in", false);
    public final EnumSetting<Type> type = enm("Type", "Vertical rises from below, Horizontal slides from the left, Bounce lifts the whole chat", Type.Horizontal).in(animation);
    public final NumberSetting speed = num("Speed", "How fast lines slide in", 0.1, 3.0, 1.0, 0.1).in(animation);
    public final NumberSetting alpha = num("Alpha", "How long a new line takes to fade in", 0, 1000, 250, 10, "None", null).withSuffix("ms").in(animation);
    public final BooleanSetting always = bool("Always", "Animates with the chat open too", false).in(animation);

    public final BooleanSetting customSuffix = bool("CustomSuffix", "Adds a suffix to what you say in chat", false);
    public final StringSetting suffix = str("Suffix", "Added to the end of your messages", "| Vanita").in(customSuffix);

    public final BooleanSetting highlight = bool("Highlight", "Colours your name where others write it", false);
    public final ColorSetting color = color("Color", "Colour of your name", new Color(-43691, true), false).in(highlight);

    public final BooleanSetting longChatHistory = bool("LongChatHistory", "Keeps " + LONG_HISTORY + " lines instead of 100", false);
    public final BooleanSetting noReset = bool("NoReset", "Keeps the chat when you leave or change servers; F3+D still clears it", false);

    /** Set while F3+D clears the chat, which NoReset lets through. */
    public static boolean clearing;

    /** We just sent a chat message or command: the next line is most likely its echo, which must not ping. */
    private boolean sentChat;
    private long bounceStart;

    public BetterChat() {
        super("BetterChat", "Customizes the chat as you please", Category.MISC);
        INSTANCE = this;
        listen(PacketEvent.Send.class, this::onSend);
        ClientSendMessageEvents.MODIFY_CHAT.register(this::withSuffix);
    }

    private void onSend(PacketEvent.Send event) {
        if (event.packet() instanceof ServerboundChatPacket || event.packet() instanceof ServerboundChatCommandPacket) sentChat = true;
    }

    private String withSuffix(String message) {
        if (!isEnabled() || !customSuffix.get() || NUMBER.matcher(message).matches()) return message;
        String add = " " + suffix.get();
        return message + add.substring(0, Math.max(0, Math.min(add.length(), 256 - message.length())));
    }

    public static boolean longHistory() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.longChatHistory.get();
    }

    public static boolean keepChat() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.noReset.get() && !clearing;
    }

    /** What a new chat line becomes; plays the mention sound and starts Bounce on the way. */
    public Component onMessage(Component text, GuiMessageTag tag) {
        boolean own = sentChat;
        sentChat = false;
        String name = MC.getUser().getName();
        boolean mentioned = !own && !name.isEmpty()
                && text.getString().toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT));

        // PMSound already plays for whispers.
        if (mentioned && mentionSound.get() && !(PMSound.on() && PMSound.isIncomingWhisper(text.getString()))) {
            ClientSound s = sound.getSound();
            if (s != null) SoundPlayer.play(s, volume.getFloat() / 100f, false);
        }
        if (animation.get() && type.get() == Type.Bounce) bounceStart = System.currentTimeMillis();

        Component out = text;
        if (mentioned && highlight.get()) out = colourName(out, name, color.getRGB() & 0xFFFFFF);
        if (timestamps.get() && (isSystem(tag) || !onlyServer.get())) out = stamp().append(out);
        return out;
    }

    private static boolean isSystem(GuiMessageTag tag) {
        return tag == null || tag == GuiMessageTag.system() || tag == GuiMessageTag.systemSinglePlayer() || tag == GuiMessageTag.chatNotSecure();
    }

    private MutableComponent stamp() {
        String left = leftBracket.get();
        String time = new SimpleDateFormat(format.get().pattern).format(new Date());
        String right = rightBracket.get();
        if (rainbow.get()) {
            MutableComponent out = Component.empty();
            String all = left + time + right;
            float[] hsb = Color.RGBtoHSB(textColor.get().getRed(), textColor.get().getGreen(), textColor.get().getBlue(), null);
            for (int i = 0; i < all.length(); i++) {
                float hue = hsb[0] + i * rainbowAmount.getFloat() / 100f;
                int rgb = Color.HSBtoRGB(hue - (float) Math.floor(hue), 1f, 1f) & 0xFFFFFF;
                out.append(Component.literal(String.valueOf(all.charAt(i))).withStyle(s -> s.withColor(rgb)));
            }
            return out.append(" ");
        }
        int bracket = bracketsColor.getRGB() & 0xFFFFFF;
        int text = textColor.getRGB() & 0xFFFFFF;
        return Component.empty()
                .append(Component.literal(left).withStyle(s -> s.withColor(bracket)))
                .append(Component.literal(time).withStyle(s -> s.withColor(text)))
                .append(Component.literal(right).withStyle(s -> s.withColor(bracket)))
                .append(" ");
    }

    /** {@code text} with every {@code name} in {@code rgb}, keeping the rest of each piece's style (clicks, hovers). */
    private static Component colourName(Component text, String name, int rgb) {
        String lower = name.toLowerCase(Locale.ROOT);
        MutableComponent out = Component.empty();
        text.visit((style, piece) -> {
            String pieceLower = piece.toLowerCase(Locale.ROOT);
            int from = 0;
            int at;
            while ((at = pieceLower.indexOf(lower, from)) >= 0) {
                if (at > from) out.append(Component.literal(piece.substring(from, at)).setStyle(style));
                out.append(Component.literal(piece.substring(at, at + name.length())).setStyle(style.withColor(rgb)));
                from = at + name.length();
            }
            if (from < piece.length()) out.append(Component.literal(piece.substring(from)).setStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    // ---- Animation, asked per drawn line by MixinChatComponent ----

    public boolean animates(boolean chatOpen) {
        return isEnabled() && animation.get() && (always.get() || !chatOpen);
    }

    /** Milliseconds since a line added on gui tick {@code addedTime} appeared. */
    private static float age(int addedTime) {
        float partial = MC.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        return (MC.gui.hud.getGuiTicks() - addedTime + partial) * 50f;
    }

    /** 0 when the slide starts, 1 when it is done; eased out. */
    private float slide(float ageMs) {
        float t = Math.min(1f, Math.max(0f, ageMs * speed.getFloat() / SLIDE_MS));
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    public float lineAlpha(int addedTime) {
        float ms = alpha.getFloat();
        return ms <= 0 ? 1f : Math.min(1f, Math.max(0f, age(addedTime) / ms));
    }

    public float lineX(int addedTime, float chatWidth) {
        Type t = type.get();
        if (t != Type.Horizontal && t != Type.Both) return 0;
        return -(1f - slide(age(addedTime))) * chatWidth;
    }

    public float lineY(int addedTime, float lineHeight) {
        Type t = type.get();
        if (t == Type.Bounce) return (1f - slide(System.currentTimeMillis() - bounceStart)) * lineHeight;
        if (t != Type.Vertical && t != Type.Both) return 0;
        return (1f - slide(age(addedTime))) * lineHeight;
    }
}
