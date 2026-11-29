package vanita.client.impl.util.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;

public class RenderUtil {

    /** Shared antialiased world line; width is in physical screen pixels. */
    public static void drawLine(PoseStack stack, Vec3 start, Vec3 end, Color color, float lineWidth) {
        try (LineRenderer lines = LineRenderer.begin(stack)) {
            lines.line(start.x, start.y, start.z, end.x, end.y, end.z, color.getRGB(), lineWidth);
        }
    }

    /** All twelve edges share the same antialiased line batch and one GPU submission. */
    public static void drawBoxOutline(PoseStack stack, AABB box, Color color, float lineWidth) {
        try (LineRenderer lines = LineRenderer.begin(stack)) {
            lines.box(box, color.getRGB(), lineWidth);
        }
    }

    public static void drawBoxFilled(PoseStack stack, AABB box, Color c) {
        try (FillRenderer fills = FillRenderer.begin(stack)) {
            fills.box(box, c.getRGB());
        }
    }

    public static void rect(GuiGraphicsExtractor ctx, double x, double y, double x2, double y2, int color) {
        ctx.fill((int) x, (int) y, (int) x2, (int) y2, color);
    }

    public static void drawRectOutline(GuiGraphicsExtractor ctx, int x, int y, int x2, int y2, int color) {
        ctx.outline(x, y, x2 - x, y2 - y, color);
    }

    public static void verticalGradient(GuiGraphicsExtractor ctx, double x, double y, double x2, double y2, Color top, Color bottom) {
        ctx.fillGradient((int) x, (int) y, (int) x2, (int) y2, top.getRGB(), bottom.getRGB());
    }

    public static void horizontalGradient(GuiGraphicsExtractor ctx, double x, double y, double x2, double y2, Color left, Color right) {
        int x0 = (int) x;
        int x1 = (int) x2;
        int yy0 = (int) y;
        int yy1 = (int) y2;
        int width = Math.max(1, x1 - x0);
        for (int i = 0; i < width; i++) {
            float f = width <= 1 ? 0f : i / (float) (width - 1);
            int r = (int) (left.getRed() + (right.getRed() - left.getRed()) * f);
            int g = (int) (left.getGreen() + (right.getGreen() - left.getGreen()) * f);
            int b = (int) (left.getBlue() + (right.getBlue() - left.getBlue()) * f);
            int a = (int) (left.getAlpha() + (right.getAlpha() - left.getAlpha()) * f);
            ctx.fill(x0 + i, yy0, x0 + i + 1, yy1, new Color(r, g, b, a).getRGB());
        }
    }
}
