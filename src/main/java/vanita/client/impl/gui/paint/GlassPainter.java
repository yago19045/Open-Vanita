package vanita.client.impl.gui.paint;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.color.AccentColor;
import vanita.client.impl.gui.GlassBlur;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.HUD;
import vanita.client.impl.util.render.RenderUtil;
import vanita.client.impl.util.render.Shapes;

import static vanita.client.impl.gui.paint.GuiPainter.fade;

/**
 * Liquid Glass, minimalist: blurred glass columns with a faint tint of the theme colour, a thin light edge, pills
 * for enabled modules, thin sliders and pill switches, and small glass capsules on the HUD.
 */
public final class GlassPainter implements GuiPainter {
    public static final GlassPainter INSTANCE = new GlassPainter();

    private static final float RADIUS = 5f;
    private static final float SWITCH_W = 11f;
    private static final float SWITCH_H = 6f;

    private GlassPainter() {}

    private static int accent() {
        return AccentColor.get(255).getRGB() & 0xFFFFFF;
    }

    @Override
    public boolean frame(GuiGraphicsExtractor g, float x, float y, float x2, float headerBottom, float bottom,
                         String title, int count, float textY, int alpha) {
        float a = alpha / 255f;
        GlassBlur.rounded(g, x, y, x2, bottom, RADIUS, alpha);
        Shapes.rounded(g, x, y, x2, bottom, RADIUS, fade(0x66101014, a));
        Shapes.rounded(g, x, y, x2, bottom, RADIUS, fade(0x22000000 | accent(), a));
        Shapes.roundedOutline(g, x, y, x2, bottom, RADIUS, fade(0x30FFFFFF, a));
        RenderUtil.rect(g, x + RADIUS, y, x2 - RADIUS, y + 1, fade(0x60FFFFFF, a));
        RenderUtil.rect(g, x + 4, headerBottom + 1, x2 - 4, headerBottom + 1.5f, fade(0x18FFFFFF, a));
        Manager.FONT.draw(g, title, x + 5, textY, fade(0xFFFFFFFF, a), false);
        if (count >= 0) {
            String text = Integer.toString(count);
            float scale = 0.75f;
            Matrix3x2fStack pose = g.pose();
            pose.pushMatrix();
            pose.translate(x2 - 5 - Manager.FONT.width(text) * scale, textY + 2);
            pose.scale(scale, scale);
            Manager.FONT.draw(g, text, 0, 0, fade(0x80FFFFFF, a), false);
            pose.popMatrix();
        }
        return true;
    }

    @Override
    public boolean moduleRow(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float enabled, float hover, int alpha) {
        float a = alpha / 255f;
        if (hover > 0.001f) Shapes.rounded(g, x + 2, y + 1, x2 - 2, y2 - 1, 4, fade(0x14FFFFFF, a * hover));
        if (enabled > 0.001f) {
            float r = Math.max(1f, (y2 - y - 2) / 2f);
            Shapes.rounded(g, x + 2, y + 1, x2 - 2, y2 - 1, r, fade(0x99000000 | accent(), a * enabled));
            Shapes.roundedOutline(g, x + 2, y + 1, x2 - 2, y2 - 1, r, fade(0x40FFFFFF, a * enabled));
        }
        return true;
    }

    @Override
    public boolean toggle(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float on, int alpha) {
        float a = alpha / 255f;
        float cy = (y + y2) / 2f;
        float tx2 = x2 - 3;
        float tx = tx2 - SWITCH_W;
        float half = SWITCH_H / 2f;
        Shapes.rounded(g, tx, cy - half, tx2, cy + half, half, fade(0x40FFFFFF, a));
        if (on > 0.001f) Shapes.rounded(g, tx, cy - half, tx2, cy + half, half, fade(0xE0000000 | accent(), a * on));
        Shapes.disc(g, tx + half + (SWITCH_W - SWITCH_H) * on, cy, half - 1f, fade(0xFFFFFFFF, a));
        return true;
    }

    @Override
    public float toggleRoom() {
        return 14f;
    }

    @Override
    public boolean slider(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float fill, int alpha) {
        float a = alpha / 255f;
        float tx = x + 2;
        float tx2 = x2 - 2;
        float ty = y2 - 2.5f;
        float fx = tx + (tx2 - tx) * Math.max(0f, Math.min(1f, fill));
        Shapes.rounded(g, tx, ty - 0.75f, tx2, ty + 0.75f, 0.75f, fade(0x30FFFFFF, a));
        Shapes.rounded(g, tx, ty - 0.75f, Math.max(tx + 1.5f, fx), ty + 0.75f, 0.75f, fade(0xFF000000 | accent(), a));
        Shapes.disc(g, fx, ty, 2f, fade(0xFFFFFFFF, a));
        return true;
    }

    @Override
    public boolean choiceRow(GuiGraphicsExtractor g, float x, float y, float x2, float y2, int alpha) {
        float a = alpha / 255f;
        Shapes.rounded(g, x + 1, y, x2 - 1, y2, 3, fade(0x10FFFFFF, a));
        Shapes.rounded(g, x + 3, y2 - 1.25f, x2 - 3, y2 - 0.25f, 0.5f, fade(0x90000000 | accent(), a));
        return true;
    }

    @Override
    public boolean settingsFrame(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float enabled, int alpha) {
        RenderUtil.rect(g, x, y + 1, x + 0.5f, y2 - 1, fade(0x50000000 | accent(), alpha / 255f * enabled));
        return true;
    }

    @Override
    public boolean hover(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float hover, int alpha) {
        Shapes.rounded(g, x + 1, y, x2 - 1, y2, 3, fade(0x12FFFFFF, alpha / 255f * hover));
        return true;
    }

    @Override
    public boolean scrollBar(GuiGraphicsExtractor g, float x, float y, float x2, float y2, int alpha) {
        Shapes.rounded(g, x2 - 1.5f, y, x2 - 0.5f, y2, 0.5f, fade(0xA0000000 | accent(), alpha / 255f));
        return true;
    }

    @Override
    public boolean hudPlate(GuiGraphicsExtractor g, float x, float y, float x2, float y2, int alpha) {
        float a = alpha / 255f;
        float r = Math.min(4f, (y2 - y) / 2f);
        HUD hud = HUD.getInstance();
        if (hud == null || hud.glassBlur.get()) GlassBlur.rounded(g, x, y, x2, y2, r, alpha);
        Shapes.rounded(g, x, y, x2, y2, r, fade(0x55101014, a));
        Shapes.rounded(g, x, y, x2, y2, r, fade(0x1A000000 | accent(), a));
        Shapes.roundedOutline(g, x, y, x2, y2, r, fade(0x25FFFFFF, a));
        return true;
    }
}
