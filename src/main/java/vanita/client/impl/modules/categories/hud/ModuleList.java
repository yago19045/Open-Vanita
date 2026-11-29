package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.HUD;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.ClientThemeStore;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The modules that are on (Mio's ModuleList): each slides in from the side of the screen it is on and slides out
 * when turned off, the rows below closing the gap. On the right half the names are right-aligned; on the bottom
 * half the list grows upward.
 */
@AutoService(Module.class)
public class ModuleList extends Hud {
    public enum Sort { Length, Alphabet }

    public final EnumSetting<Sort> sort = enm("Sort", "Longest names first, or A to Z", Sort.Length);
    public final BooleanSetting onlyBound = bool("OnlyBound", "Only modules with a bind", false);
    public final BooleanSetting info = bool("Info", "The mode or target beside the name, as \"[Grim]\"", true);
    public final BooleanSetting animate = bool("Animate", "Slides the names in and out", true);
    public final NumberSetting speed = num("Speed", "How fast the names slide", animate::get, 1f, 20f, 8f);

    /** How far each module is in, from 0 (gone) to 1 (fully shown). */
    private final Map<Module, Float> shown = new HashMap<>();
    private long last;

    public ModuleList() {
        super("ModuleList", "Shows the modules that are on", 60, 10);
    }


    private boolean listed(Module m) {
        return m.isEnabled() && m.getDrawn() && !(m instanceof Hud) && m != GUI.INSTANCE
                && (!onlyBound.get() || !m.bind.get().isNone());
    }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        long now = System.nanoTime();
        float step = last == 0 ? 1f : Math.min(1f, (now - last) / 1e9f * speed.getFloat());
        last = now;
        // Every module of both AntiCheat sets: after a Mode change the old set's names slide out instead of staying.
        advance(shown, Manager.MODULE.all(), this::listed, animate.get(), step);

        List<Module> rows = new ArrayList<>(shown.keySet());
        if (sort.get() == Sort.Alphabet) rows.sort(Comparator.comparing(m -> m.getName().toLowerCase(Locale.ROOT)));
        else rows.sort(Comparator.comparingInt((Module m) -> -textWidth(m.getName() + suffix(m))).thenComparing(Module::getName));

        int lineH = textHeight();
        int maxWidth = 0;
        float total = 0;
        for (Module m : rows) {
            maxWidth = Math.max(maxWidth, textWidth(m.getName() + suffix(m)));
            total += lineH * ease(shown.get(m));
        }
        if (rows.isEmpty()) {
            maxWidth = 60;
            markEmpty();
        }
        setWidth(maxWidth);
        setHeight(Math.max(lineH, total));

        boolean right = getPosX() > 0.5f;
        boolean bottom = getPosY() > 0.5f;
        float y = bottom ? getY() + getHeight() - lineH : getY();
        for (int i = 0; i < rows.size(); i++) {
            Module m = rows.get(i);
            float e = ease(shown.get(m));
            String suffix = suffix(m);
            int w = textWidth(m.getName() + suffix);
            // Off screen when e is 0: slides past the side the list is on.
            float slide = (w + 4) * (1f - e);
            float x = right ? getX() + maxWidth - w + slide : getX() - slide;
            Color c = color(i);
            int alpha = Math.round(255 * e);
            // The font draws an alpha under 4 as opaque.
            if (alpha >= 4) {
                ClientThemeStore.active().painter().hudPlate(ctx, x - 2, y, x + w + 2, y + lineH, alpha);
                drawText(ctx, m.getName(), x, y, alpha << 24 | (c.getRGB() & 0xFFFFFF));
                if (!suffix.isEmpty()) drawText(ctx, suffix, x + textWidth(m.getName()), y, alpha << 24 | 0xFFFFFF);
            }
            y += (bottom ? -lineH : lineH) * e;
        }
    }

    /**
     * Moves each of {@code modules} one {@code step} toward shown (when {@code listed}) or gone; a gone one leaves
     * {@code shown}. Without {@code animate} a module is fully shown or gone at once.
     */
    static void advance(Map<Module, Float> shown, Iterable<Module> modules, Predicate<Module> listed, boolean animate, float step) {
        for (Module m : modules) {
            boolean on = listed.test(m);
            float t = shown.getOrDefault(m, 0f);
            t = !animate ? (on ? 1f : 0f) : on ? Math.min(1f, t + step) : Math.max(0f, t - step);
            if (t > 0f) shown.put(m, t);
            else shown.remove(m);
        }
    }

    /** " [info]" with gray brackets and white info, as Mio's; empty without info. */
    private String suffix(Module m) {
        if (!info.get()) return "";
        String text = m.getInfo();
        if (text == null || text.isEmpty()) return "";
        return ChatFormatting.GRAY + " [" + ChatFormatting.WHITE + text + ChatFormatting.GRAY + "]";
    }

    /** Ease-out cubic, as Mio's. */
    private static float ease(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }

    private static Color color(int i) {
        HUD hud = HUD.getInstance();
        if (hud != null) return hud.getColor(i);
        return GUI.INSTANCE != null ? GUI.INSTANCE.theme.get() : Color.WHITE;
    }
}
