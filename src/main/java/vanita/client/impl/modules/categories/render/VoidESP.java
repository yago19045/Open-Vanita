package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Disa's VoidESP: every column within Range whose bottom block is not bedrock, where you can fall into the void.
 * Drawn on the world's bottom layer as a fill and an outline, each Normal or Gradient (fading in going up).
 */
@AutoService(Module.class)
public class VoidESP extends Module {
    public enum Mode { None, Normal, Gradient }

    public final NumberSetting range = num("Range", "How far around you void holes are found", 1, 50, 10, 1, null, null).withSuffix("m");

    public final EnumSetting<Mode> fill = enm("Fill", "How the holes are filled", Mode.Normal);
    public final NumberSetting fillHeight = num("FillHeight", "Height of the fill", () -> fill.get() != Mode.None, 0.0, 2.0, 1.0, 0.1, null, null);
    public final ColorSetting fillColor = color("FillColor", "Color of the fill", () -> fill.get() != Mode.None, new Color(255, 0, 0, 60), true);

    public final EnumSetting<Mode> outline = enm("Outline", "How the holes are outlined", Mode.Normal);
    public final NumberSetting outlineHeight = num("OutlineHeight", "Height of the outline", () -> outline.get() != Mode.None, 0.0, 2.0, 1.0, 0.1, null, null);
    public final ColorSetting outlineColor = color("OutlineColor", "Color of the outline", () -> outline.get() != Mode.None, new Color(255, 0, 0, 255), true);

    private final List<BlockPos> holes = new ArrayList<>();

    public VoidESP() {
        super("VoidESP", "Highlights blocks where you can fall into the void", Category.RENDER);
    }

    @Override
    public void onDisable() {
        holes.clear();
    }

    @Override
    public void onTick() {
        holes.clear();
        LocalPlayer player = MC.player;
        ClientLevel level = MC.level;
        if (player == null || level == null) return;
        int r = range.getInt();
        int px = player.getBlockX(), pz = player.getBlockZ(), bottom = level.getMinY();
        for (int x = px - r; x < px + r; x++) {
            for (int z = pz - r; z < pz + r; z++) {
                BlockPos pos = new BlockPos(x, bottom, z);
                if (level.getBlockState(pos).is(Blocks.BEDROCK)) continue;
                if (!level.getWorldBorder().isWithinBounds(pos)) continue;
                holes.add(pos);
            }
        }
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (holes.isEmpty()) return;
        if (fill.get() != Mode.None) {
            int color = fillColor.get().getRGB();
            int bottom = fill.get() == Mode.Gradient ? 0 : color;
            try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
                for (BlockPos pos : holes) fills.gradientBox(box(pos, fillHeight.getDouble()), bottom, color);
            }
        }
        if (outline.get() != Mode.None) {
            int color = outlineColor.get().getRGB();
            int bottom = outline.get() == Mode.Gradient ? 0 : color;
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
                for (BlockPos pos : holes) lines.gradientBox(box(pos, outlineHeight.getDouble()), bottom, color, 1.0f);
            }
        }
    }

    private static AABB box(BlockPos pos, double height) {
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + height, pos.getZ() + 1);
    }

    @Override
    public String getInfo() {
        return String.valueOf(holes.size());
    }
}
