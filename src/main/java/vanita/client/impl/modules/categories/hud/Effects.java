package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.gui.hud.HudEditorPage;
import vanita.client.impl.modules.Module;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Every effect on you with its level and time left, each in the effect's own colour. */
@AutoService(Module.class)
public class Effects extends Hud {

    private record Line(String text, int color) {}

    public Effects() {
        super("Effects", "Your effects and how long they last", 80, 9);
    }


    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        if (MC.player == null) return;
        List<MobEffectInstance> active = new ArrayList<>(MC.player.getActiveEffects());
        active.sort(Comparator.comparingInt((MobEffectInstance e) -> e.isInfiniteDuration() ? Integer.MAX_VALUE : e.getDuration()).reversed());
        List<Line> lines = new ArrayList<>();
        for (MobEffectInstance instance : active) {
            MobEffect effect = instance.getEffect().value();
            String text = effect.getDisplayName().getString() + level(instance.getAmplifier())
                    + " " + duration(instance.getDuration(), instance.isInfiniteDuration());
            lines.add(new Line(text, 0xFF000000 | effect.getColor()));
        }
        // No effects: a sample so it can still be dragged in the editor.
        if (lines.isEmpty() && HudEditorPage.editing()) lines.add(new Line("Speed II 1:30", 0xFF33EBFF));

        if (lines.isEmpty()) markEmpty();

        int width = 20;
        for (Line line : lines) width = Math.max(width, textWidth(line.text()));
        setWidth(width);
        setHeight(Math.max(lines.size(), 1) * textHeight());

        // Follows the corner it is in: right-aligned on the right half, growing upward on the bottom half.
        boolean right = getPosX() > 0.5f;
        boolean bottom = getPosY() > 0.5f;
        float y = bottom ? getY() + getHeight() - textHeight() : getY();
        for (Line line : lines) {
            float x = right ? getX() + width - textWidth(line.text()) : getX();
            drawText(context, line.text(), x, y, line.color());
            y += bottom ? -textHeight() : textHeight();
        }
    }

    /** " II" for amplifier 1 and so on; nothing at level I. */
    static String level(int amplifier) {
        int level = amplifier + 1;
        if (level <= 1) return "";
        String[] roman = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return " " + (level < roman.length ? roman[level] : String.valueOf(level));
    }

    /** Time left as m:ss (h:mm:ss past an hour), or ** for an endless effect. */
    static String duration(int ticks, boolean infinite) {
        if (infinite) return "**:**";
        int seconds = Math.max(0, ticks) / 20;
        int hours = seconds / 3600;
        int minutes = seconds / 60 % 60;
        int secs = seconds % 60;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, minutes, secs) : String.format("%d:%02d", minutes, secs);
    }
}
