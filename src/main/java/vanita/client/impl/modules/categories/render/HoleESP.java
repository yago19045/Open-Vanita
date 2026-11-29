package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.ListMode;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.Pipelines;
import vanita.client.impl.util.render.chams.ChamsBloom;
import com.mojang.blaze3d.pipeline.RenderTarget;
import vanita.client.impl.util.world.HoleFinder;
import vanita.client.impl.util.world.HoleFinder.Hole;
import vanita.client.impl.util.world.Holes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class HoleESP extends Module {

    public final NumberSetting range = num("Range", "Scan radius in blocks", 1, 16, 8, 1);
    public final BooleanSetting doubles = bool("Doubles", "Also show 1x2 holes", true);
    public final BooleanSetting fade = bool("Fade", "Holes fade out as you move away, from FadeStart to the end of Range", false);
    public final NumberSetting fadeStart = num("FadeStart", "Holes closer than this are drawn at full color", fade::get, 0, 16, 4, 0.5f, null, null).withSuffix("m");
    public final EnumSetting<Fill> fill = enm("Fill", "Fill mode", Fill.Normal);
    public final NumberSetting fillHeight = num("FillHeight", "Fill height", () -> fill.get() != Fill.None, 0.0f, 2.0f, 1.0f);
    public final EnumSetting<Outline> outline = enm("Outline", "Outline mode; Box crosses every face", Outline.Normal);
    public final NumberSetting outlineHeight = num("OutlineHeight", "Outline height", () -> outline.get() != Outline.None, 0.0f, 2.0f, 1.0f);
    public final NumberSetting lineWidth = num("LineWidth", "Outline width", () -> outline.get() != Outline.None, 0.1f, 5.0f, 1.0f);
    public final BooleanSetting bloom = bool("Bloom", "Glow around the outline lines", false);
    public final NumberSetting bloomRadius = num("Radius", "How far the glow spreads", 1.0f, 20.0f, 8.0f, 0.5f).in(bloom);
    public final NumberSetting bloomFactor = num("Factor", "Glow intensity", 0.5f, 2.0f, 1.0f, 0.05f).in(bloom);
    public final NumberSetting bloomOverlap = num("Overlap", "How much glow stays over the lines themselves", 0.0f, 3.0f, 1.0f, 0.05f).in(bloom);

    public final ColorSetting bedrockFill = color("BedrockFill", "Fill of holes walled only by bedrock",
            () -> fill.get() != Fill.None, new Color(60, 220, 90, 40), true);
    public final ColorSetting bedrockOutline = color("BedrockOutline", "Outline of holes walled only by bedrock",
            () -> outline.get() != Outline.None, new Color(60, 220, 90, 255), true);
    public final ColorSetting mixedFill = color("MixedFill", "Fill of holes mixing bedrock and obsidian",
            () -> fill.get() != Fill.None, new Color(235, 200, 60, 40), true).shade(Shade.SHIFT);
    public final ColorSetting mixedOutline = color("MixedOutline", "Outline of holes mixing bedrock and obsidian",
            () -> outline.get() != Outline.None, new Color(235, 200, 60, 255), true).shade(Shade.SHIFT);
    public final ColorSetting obsidianFill = color("ObsidianFill", "Fill of holes walled only by breakable blocks",
            () -> fill.get() != Fill.None, new Color(230, 60, 60, 40), true).shade(Shade.SHIFT_BACK);
    public final ColorSetting obsidianOutline = color("ObsidianOutline", "Outline of holes walled only by breakable blocks",
            () -> outline.get() != Outline.None, new Color(230, 60, 60, 255), true).shade(Shade.SHIFT_BACK);
    public final ColorSetting coveredFill = color("CoveredFill", "Fill of holes with bedrock or obsidian over the head (self trapped)",
            () -> fill.get() != Fill.None, new Color(170, 170, 185, 40), true).shade(Shade.MUTED);
    public final ColorSetting coveredOutline = color("CoveredOutline", "Outline of holes with bedrock or obsidian over the head (self trapped)",
            () -> outline.get() != Outline.None, new Color(170, 170, 185, 255), true).shade(Shade.MUTED);

    public final BooleanSetting preview = bool("Preview", "Also shows holes filled or covered with breakable blocks", false);
    public final EnumSetting<ListMode> previewMode = enm("Mode", "BlackList: any block but the list may cover a hole; WhiteList: only the list", ListMode.BlackList).in(preview);
    public final RegistryListSetting previewBlocks = blocks("Blocks", "Blocks for Mode").in(preview);
    public final EnumSetting<Fill> previewFill = enm("Fill", "Fill mode of filled holes", Fill.Normal).in(preview);
    public final NumberSetting previewFillHeight = num("FillHeight", "Fill height of filled holes", () -> previewFill.get() != Fill.None, 0.0f, 2.0f, 1.0f).in(preview);
    public final EnumSetting<Outline> previewOutline = enm("Outline", "Outline mode of filled holes; Box crosses every face", Outline.Normal).in(preview);
    public final NumberSetting previewOutlineHeight = num("OutlineHeight", "Outline height of filled holes", () -> previewOutline.get() != Outline.None, 0.0f, 2.0f, 1.0f).in(preview);
    public final NumberSetting previewLineWidth = num("LineWidth", "Outline width of filled holes", () -> previewOutline.get() != Outline.None, 0.1f, 5.0f, 1.0f).in(preview);
    public final ColorSetting previewBedrockFill = color("BedrockFill", "Fill of filled holes walled only by bedrock",
            () -> previewFill.get() != Fill.None, new Color(60, 220, 200, 30), true).in(preview);
    public final ColorSetting previewBedrockOutline = color("BedrockOutline", "Outline of filled holes walled only by bedrock",
            () -> previewOutline.get() != Outline.None, new Color(60, 220, 200, 200), true).in(preview);
    public final ColorSetting previewMixedFill = color("MixedFill", "Fill of filled holes mixing bedrock and obsidian",
            () -> previewFill.get() != Fill.None, new Color(150, 120, 255, 30), true).shade(Shade.SHIFT).in(preview);
    public final ColorSetting previewMixedOutline = color("MixedOutline", "Outline of filled holes mixing bedrock and obsidian",
            () -> previewOutline.get() != Outline.None, new Color(150, 120, 255, 200), true).shade(Shade.SHIFT).in(preview);
    public final ColorSetting previewObsidianFill = color("ObsidianFill", "Fill of filled holes walled only by breakable blocks",
            () -> previewFill.get() != Fill.None, new Color(255, 120, 200, 30), true).shade(Shade.SHIFT_BACK).in(preview);
    public final ColorSetting previewObsidianOutline = color("ObsidianOutline", "Outline of filled holes walled only by breakable blocks",
            () -> previewOutline.get() != Outline.None, new Color(255, 120, 200, 200), true).shade(Shade.SHIFT_BACK).in(preview);
    public final ColorSetting previewCoveredFill = color("CoveredFill", "Fill of filled holes with bedrock or obsidian over the head",
            () -> previewFill.get() != Fill.None, new Color(115, 115, 130, 30), true).shade(Shade.MUTED).in(preview);
    public final ColorSetting previewCoveredOutline = color("CoveredOutline", "Outline of filled holes with bedrock or obsidian over the head",
            () -> previewOutline.get() != Outline.None, new Color(115, 115, 130, 200), true).shade(Shade.MUTED).in(preview);

    /** One look for a set of holes; open and filled holes each have their own. */
    private record Style(EnumSetting<Fill> fill, NumberSetting fillHeight, EnumSetting<Outline> outline,
                         NumberSetting outlineHeight, NumberSetting lineWidth,
                         ColorSetting bedrockFill, ColorSetting bedrockOutline, ColorSetting mixedFill,
                         ColorSetting mixedOutline, ColorSetting obsidianFill, ColorSetting obsidianOutline,
                         ColorSetting coveredFill, ColorSetting coveredOutline) {

        Color fillColor(Found found) {
            if (found.roofed()) return coveredFill.get();
            Hole hole = found.hole();
            return switch (hole.safety()) {
                case BEDROCK -> bedrockFill.get();
                case MIXED -> mixedFill.get();
                case OBSIDIAN -> obsidianFill.get();
            };
        }

        Color outlineColor(Found found) {
            if (found.roofed()) return coveredOutline.get();
            Hole hole = found.hole();
            return switch (hole.safety()) {
                case BEDROCK -> bedrockOutline.get();
                case MIXED -> mixedOutline.get();
                case OBSIDIAN -> obsidianOutline.get();
            };
        }
    }

    private final Style openStyle = new Style(fill, fillHeight, outline, outlineHeight, lineWidth,
            bedrockFill, bedrockOutline, mixedFill, mixedOutline, obsidianFill, obsidianOutline, coveredFill, coveredOutline);
    private final Style previewStyle = new Style(previewFill, previewFillHeight, previewOutline, previewOutlineHeight,
            previewLineWidth, previewBedrockFill, previewBedrockOutline, previewMixedFill, previewMixedOutline,
            previewObsidianFill, previewObsidianOutline, previewCoveredFill, previewCoveredOutline);

    /** A hole and whether a blast-proof block sits over its head. */
    private record Found(Hole hole, boolean roofed) {}

    private List<Found> holes = List.of();
    /** Preview: holes filled with breakable blocks. */
    private List<Found> filled = List.of();

    public HoleESP() {
        super("HoleESP", "Highlights safe holes around you", Category.RENDER);
    }

    @Override
    public void onDisable() {
        holes = List.of();
        filled = List.of();
    }

    @Override
    public void onTick() {
        if (MC.level == null || MC.player == null) {
            holes = List.of();
            filled = List.of();
            return;
        }
        BlockPos origin = MC.player.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        HoleFinder.Surface surface = (x, y, z) -> Holes.kind(MC.level.getBlockState(cursor.set(x, y, z)));

        // A filled hole may only hold blocks the Mode lets through; bedrock and blast-proof blocks never count.
        boolean previewing = preview.get();
        ListMode mode = previewMode.get();
        BlockPos.MutableBlockPos inside = new BlockPos.MutableBlockPos();
        HoleFinder.Filler filler = (x, y, z) -> mode.allows(previewBlocks.contains(MC.level.getBlockState(inside.set(x, y, z)).getBlock()));

        int r = range.getInt();
        List<Found> found = new ArrayList<>();
        List<Found> foundFilled = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) continue;
                    int x = origin.getX() + dx, y = origin.getY() + dy, z = origin.getZ() + dz;
                    Hole hole = HoleFinder.find(surface, x, y, z, doubles.get());
                    if (hole != null) {
                        found.add(new Found(hole, HoleFinder.roofed(surface, hole)));
                    } else if (previewing) {
                        hole = HoleFinder.findCovered(surface, filler, x, y, z, doubles.get());
                        if (hole != null) foundFilled.add(new Found(hole, HoleFinder.roofed(surface, hole)));
                    }
                }
            }
        }
        holes = found;
        filled = foundFilled;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null) return;
        Vec3 eye = MC.player.getPosition(event.partialTicks());
        render(event, holes, openStyle, eye);
        if (preview.get()) render(event, filled, previewStyle, eye);
        if (bloom.get()) {
            ChamsBloom.composite(bloomRadius.getFloat(), bloomFactor.getFloat(), bloomOverlap.getFloat());
        }
    }

    private void render(Render3DEvent event, List<Found> snapshot, Style style, Vec3 from) {
        if (snapshot.isEmpty()) return;
        float[] alpha = new float[snapshot.size()];
        for (int i = 0; i < alpha.length; i++) alpha[i] = fadeOf(snapshot.get(i).hole(), from);

        Fill fill = style.fill().get();
        if (fill != Fill.None) {
            try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
                for (int i = 0; i < alpha.length; i++) {
                    if (alpha[i] <= 0f) continue;
                    Found found = snapshot.get(i);
                    int argb = faded(style.fillColor(found), alpha[i]);
                    int top = fill == Fill.Gradient ? argb & 0x00FFFFFF : argb;
                    fills.gradientBox(boxOf(found.hole(), style.fillHeight().getDouble()), argb, top);
                }
            }
        }
        Outline outline = style.outline().get();
        if (outline != Outline.None) {
            float width = style.lineWidth().getFloat();
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
                for (int i = 0; i < alpha.length; i++) {
                    if (alpha[i] <= 0f) continue;
                    Found found = snapshot.get(i);
                    AABB box = boxOf(found.hole(), style.outlineHeight().getDouble());
                    int argb = faded(style.outlineColor(found), alpha[i]);
                    lines.gradientBox(box, argb, outline == Outline.Gradient ? argb & 0x00FFFFFF : argb, width);
                    if (outline == Outline.Box) crossFaces(lines, box, argb, width);
                }
            }
            if (bloom.get()) {
                RenderTarget layer = ChamsBloom.layer();
                try (LineRenderer lines = LineRenderer.begin(event.getMatrix(), Pipelines.LINE_AA_PIPELINE, layer, false)) {
                    for (int i = 0; i < alpha.length; i++) {
                        if (alpha[i] <= 0f) continue;
                        Found found = snapshot.get(i);
                        AABB box = boxOf(found.hole(), style.outlineHeight().getDouble());
                        int argb = faded(style.outlineColor(found), alpha[i]);
                        lines.gradientBox(box, argb, outline == Outline.Gradient ? argb & 0x00FFFFFF : argb, width);
                        if (outline == Outline.Box) crossFaces(lines, box, argb, width);
                    }
                }
            }
        }
    }

    /** 1 up to FadeStart, then down to 0 at the end of Range, by the distance to the hole's floor centre. */
    private float fadeOf(Hole hole, Vec3 from) {
        if (!fade.get()) return 1f;
        double dx = hole.x() + hole.sizeX() / 2.0 - from.x;
        double dy = hole.y() - from.y;
        double dz = hole.z() + hole.sizeZ() / 2.0 - from.z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double start = fadeStart.getDouble();
        double end = range.getDouble() + 1;
        if (distance <= start) return 1f;
        if (distance >= end || end <= start) return 0f;
        return (float) (1 - (distance - start) / (end - start));
    }

    private static int faded(Color color, float alpha) {
        return Math.round(color.getAlpha() * alpha) << 24 | color.getRGB() & 0x00FFFFFF;
    }

    /** Both diagonals of every face; side faces are skipped when the box is flat. */
    private static void crossFaces(LineRenderer lines, AABB b, int argb, float width) {
        double x1 = b.minX, y1 = b.minY, z1 = b.minZ;
        double x2 = b.maxX, y2 = b.maxY, z2 = b.maxZ;
        lines.line(x1, y2, z1, x2, y2, z2, argb, width);
        lines.line(x1, y2, z2, x2, y2, z1, argb, width);
        if (y2 - y1 < 1.0e-3) return;
        lines.line(x1, y1, z1, x2, y1, z2, argb, width);
        lines.line(x1, y1, z2, x2, y1, z1, argb, width);

        lines.line(x1, y1, z1, x2, y2, z1, argb, width);
        lines.line(x1, y2, z1, x2, y1, z1, argb, width);
        lines.line(x1, y1, z2, x2, y2, z2, argb, width);
        lines.line(x1, y2, z2, x2, y1, z2, argb, width);

        lines.line(x1, y1, z1, x1, y2, z2, argb, width);
        lines.line(x1, y2, z1, x1, y1, z2, argb, width);
        lines.line(x2, y1, z1, x2, y2, z2, argb, width);
        lines.line(x2, y2, z1, x2, y1, z2, argb, width);
    }

    private static AABB boxOf(Hole hole, double height) {
        return new AABB(hole.x(), hole.y(), hole.z(),
                hole.x() + hole.sizeX(), hole.y() + height, hole.z() + hole.sizeZ());
    }

    public enum Fill {
        None,
        Normal,
        Gradient
    }

    public enum Outline {
        None,
        Normal,
        Box,
        Gradient
    }
}
