package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.setting.settings.EnumSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Compass extends Hud {

    private static final String[] DIRECTIONS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final String[] DIRECTIONS_ALT = {"Z-", "X+Z-", "X+", "X+Z+", "Z+", "X-Z+", "X-", "X-Z-"};

    public final EnumSetting<MODE> mode = enm("Mode", MODE.WORLD);

    public Compass() {
        super("Compass", "Rust compass", 150, 9);
    }

    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        if (MC.level == null || MC.player == null) return;

        int x = (int) getX();
        int y = (int) getY();
        setWidth(150);
        setHeight(textHeight());

        context.enableScissor(x, y, x + (int) getWidth(), y + (int) getHeight());

        double yaw = (MC.player.getYRot() + 180.0f) % 360.0f;
        if (yaw < 0.0) {
            yaw += 360.0;
        }

        double segmentPosition = yaw / 15.0;
        double fractional = segmentPosition - Math.floor(segmentPosition);
        int currentSegment = (int) Math.floor(segmentPosition);
        int centerX = x + (int) getWidth() / 2;

        int accent = GUI.INSTANCE != null ? GUI.INSTANCE.theme.getRGB() : 0xFFA387FF;

        for (int i = -10; i <= 10; ++i) {
            int segmentIndex = (currentSegment + i + 48) % 24;
            String text = segmentIndex % 3 == 0 ? (mode.get() == MODE.WORLD ? DIRECTIONS[segmentIndex / 3] : DIRECTIONS_ALT[segmentIndex / 3]) : String.valueOf(segmentIndex * 15);

            double positionOffset = (double) i - fractional;
            double xPos = (double) centerX + positionOffset * 30.0;
            int textWidth = textWidth(text);
            int textX = (int) (xPos - (double) textWidth / 2.0);

            double distance = Math.abs(positionOffset);
            int alpha = (int) (255.0 * Math.max(0.0, 1.0 - distance * 0.3));
            alpha = Math.max(0, Math.min(255, alpha));

            boolean isCurrent = Math.abs(positionOffset) < 0.5;
            int base = isCurrent ? accent : 0xAAAAAA;
            int color = (base & 0xFFFFFF) | (alpha << 24);

            drawText(context, text, textX, y, color);
        }

        context.disableScissor();
    }

    public enum MODE {
        WORLD,
        DIRECTION
    }
}
