package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.PlayerTeam;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import java.awt.Color;
import java.util.Comparator;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's ExtraTab: the TAB list's scale, its latency as icons, as text or not at all, player heads on servers without
 * encryption, your name and your friends' highlighted, and its order (MixinPlayerTabOverlay).
 */
@AutoService(Module.class)
public class ExtraTab extends Module {
    public enum Latency { Vanilla, Text, None }

    public enum Sort { Alphabet, Socials, Latency, Length }

    public final EnumSetting<Latency> latency = enm("Latency", "How each player's latency shows", Latency.Vanilla);
    public final NumberSetting scale = num("Scale", "The list's size", 0.5, 1.5, 1.0, 0.05, null, null).withSuffix("x");
    public final BooleanSetting betterSkin = bool("BetterSkin", "Shows player heads on every server", true);
    public final BooleanSetting highlight = bool("Highlight", "Colors your name and your friends'", true);
    public final ColorSetting self = color("Self", "Your name's color", new Color(255, 0, 255)).in(highlight);
    public final BooleanSetting social = bool("Social", "Your friends in aqua", true).in(highlight);
    public final BooleanSetting sort = bool("Sort", "Orders the list your way", false);
    public final EnumSetting<Sort> mode = enm("Mode", "What the list is ordered by", Sort.Alphabet).in(sort);
    public final BooleanSetting reverse = bool("Reverse", "The other way round", false).in(sort);

    public ExtraTab() {
        super("ExtraTab", "Allows you to customize your TAB screen", Category.MISC);
        drawn.set(false);
    }

    public static ExtraTab active() {
        ExtraTab module = Manager.MODULE.get(ExtraTab.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public static float scaleOf() {
        ExtraTab module = active();
        return module == null ? 1f : module.scale.getFloat();
    }

    public static Latency latencyMode() {
        ExtraTab module = active();
        return module == null ? Latency.Vanilla : module.latency.get();
    }

    public static boolean heads() {
        ExtraTab module = active();
        return module != null && module.betterSkin.get();
    }

    /** MixinPlayerTabOverlay.getNameForDisplay: your name and your friends' recolored. */
    public static Component highlight(PlayerInfo info, Component name) {
        ExtraTab module = active();
        if (module == null || !module.highlight.get() || MC.player == null) return name;
        String player = info.getProfile().name();
        if (player.equals(MC.player.getGameProfile().name())) return name.copy().withColor(module.self.getRGB() & 0xFFFFFF);
        if (module.social.get() && Manager.FRIEND.contains(player)) return name.copy().withStyle(ChatFormatting.AQUA);
        return name;
    }

    /** MixinPlayerTabOverlay.getPlayerInfos: the order, or null for vanilla's. */
    public static Comparator<PlayerInfo> comparator() {
        ExtraTab module = active();
        if (module == null || !module.sort.get()) return null;
        Comparator<PlayerInfo> order = Comparator.<PlayerInfo>comparingInt(info -> info.getGameMode() == GameType.SPECTATOR ? 1 : 0)
                .thenComparing(info -> {
                    PlayerTeam team = info.getTeam();
                    return team == null ? "" : team.getName();
                })
                .thenComparingInt(module::weight)
                .thenComparing(info -> info.getProfile().name(), String::compareToIgnoreCase);
        return module.reverse.get() ? order.reversed() : order;
    }

    private int weight(PlayerInfo info) {
        return switch (mode.get()) {
            case Alphabet -> 0;
            case Socials -> Manager.FRIEND.contains(info.getProfile().name()) ? -1 : 0;
            case Latency -> -info.getLatency();
            case Length -> -MC.font.width(info.getProfile().name());
        };
    }

    /** The latency text's color: green to red. */
    public static int latencyColor(int ms) {
        if (ms < 0) return 0xFFAAAAAA;
        if (ms < 150) return 0xFF55FF55;
        if (ms < 300) return 0xFFFFFF55;
        if (ms < 600) return 0xFFFFAA00;
        return 0xFFFF5555;
    }
}
