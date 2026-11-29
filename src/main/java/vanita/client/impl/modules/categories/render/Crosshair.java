package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import vanita.client.impl.util.render.Shapes;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Crosshair extends Module {

    public static Crosshair INSTANCE;

    public enum Mode { Cross, Dot }

    private final EnumSetting<Mode> mode = enm("Mode", "Cross: lines around the centre. Dot: one round dot", Mode.Cross);
    private final NumberSetting thickness = num("Thickness", this::cross, 0.5f, 5.0f, 1.0f);
    private final NumberSetting length = num("Length", this::cross, 1.0f, 15.0f, 2.6f);
    private final NumberSetting gap = num("Gap", this::cross, 0.0f, 10.0f, 1.1f);
    private final NumberSetting size = num("Size", "Diameter of the dot", () -> !cross(), 0.5f, 10.0f, 2.0f, 0.25f, null, null);
    private final NumberSetting opacity = num("Opacity", 0.0f, 1.0f, 0.5f);
    private final BooleanSetting top = bool("Top", this::cross, false);
    private final BooleanSetting bottom = bool("Bottom", this::cross, true);
    private final BooleanSetting left = bool("Left", this::cross, true);
    private final BooleanSetting right = bool("Right", this::cross, true);
    private final BooleanSetting dot = bool("Dot", this::cross, false);
    private final BooleanSetting blockColorDot = bool("BlockColorDot", false);

    public Crosshair() {
        super("Crosshair", "Simple crosshair with block-aware dot", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        if (MC.player == null || MC.level == null) return;

        GuiGraphicsExtractor context = event.context();
        if (context == null) return;

        if (!cross()) {
            // the centre of the real screen, which a GUI-unit half width misses on odd sizes
            float scale = MC.getWindow().getGuiScale();
            Shapes.disc(context, MC.getWindow().getWidth() / scale / 2f, MC.getWindow().getHeight() / scale / 2f,
                    size.getFloat() / 2f, dotColor());
            return;
        }

        int scaledWidth = MC.getWindow().getGuiScaledWidth();
        int scaledHeight = MC.getWindow().getGuiScaledHeight();
        int cx = scaledWidth / 2;
        int cy = scaledHeight / 2;

        int t = Math.max(1, Math.round(thickness.getFloat()));
        int half = t / 2;
        int l = Math.max(1, Math.round(length.getFloat()));
        int g = Math.max(0, Math.round(gap.getFloat()));

        int crossColor = argb(255, 255, 255);

        if (top.get()) {
            fill(context, cx - half, cy - l - g, cx + half + 1, cy - g, crossColor);
        }
        if (bottom.get()) {
            fill(context, cx - half, cy + g + 1, cx + half + 1, cy + g + l + 1, crossColor);
        }
        if (left.get()) {
            fill(context, cx - g - l, cy - half, cx - g, cy + half + 1, crossColor);
        }
        if (right.get()) {
            fill(context, cx + g + 1, cy - half, cx + g + l + 1, cy + half + 1, crossColor);
        }

        if (dot.get()) {
            int dotSize = Math.max(1, half);
            fill(context, cx - dotSize, cy - dotSize, cx + dotSize + 1, cy + dotSize + 1, dotColor());
        }
    }

    private boolean cross() {
        return mode.get() == Mode.Cross;
    }

    /** White, or with BlockColorDot red on obsidian and bedrock and green elsewhere. */
    private int dotColor() {
        if (!blockColorDot.get()) return argb(255, 255, 255);
        HitResult hit = MC.player.pick(20.0, 0.0f, false);
        if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = ((BlockHitResult) hit).getBlockPos();
            BlockState state = MC.level.getBlockState(pos);
            if (state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK)) return argb(255, 0, 0);
        }
        return argb(0, 255, 0);
    }

    private void fill(GuiGraphicsExtractor ctx, int x0, int y0, int x1, int y1, int color) {
        int minX = Math.min(x0, x1);
        int maxX = Math.max(x0, x1);
        int minY = Math.min(y0, y1);
        int maxY = Math.max(y0, y1);
        ctx.fill(minX, minY, maxX, maxY, color);
    }

    private int argb(int r, int g, int b) {
        float o = Math.max(0.0f, Math.min(1.0f, opacity.getFloat()));
        int a = Math.round(o * 255.0f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}