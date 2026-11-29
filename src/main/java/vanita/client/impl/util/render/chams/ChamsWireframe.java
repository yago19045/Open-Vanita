package vanita.client.impl.util.render.chams;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import org.joml.Matrix4f;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.Pipelines;
import vanita.client.mixin.ModelPartAccessor;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Chams wireframe: the edges of every model cube, collected at submit time in camera-relative space and
 * drawn in the Render3DEvent with Vanita's anti-aliased lines. Client thread.
 */
public final class ChamsWireframe {
    /** Variant bits of a segment: which line pipeline draws it. */
    private static final int VARIANT_XQZ = 1;
    private static final int VARIANT_BLEND = 2;
    /** Also drawn into the Bloom layer. */
    private static final int VARIANT_BLOOM = 4;

    /** The second skin layer, left out of the whole Chams when ExtraLayer is off. */
    private static final Set<String> PLAYER_OVERLAY_PARTS =
            Set.of("hat", "jacket", "left_sleeve", "right_sleeve", "left_pants", "right_pants");
    /**
     * A humanoid's hat: its cube is the head's without the grow, so its edges would draw the head's twice.
     * Skipped only while at rest on the head (see {@link #atRest}).
     */
    private static final Set<String> HUMANOID_OVERLAY_PARTS = Set.of("hat");
    /**
     * Depth-tested edges move this far toward the camera, along the view ray, so the vanilla second skin layer
     * (0.25 to 0.5 px over the base body) does not hide them. Their place on screen does not change.
     */
    private static final float DEPTH_PULL = 1f / 16f;

    private static final int INITIAL_SEGMENTS = 64 * CubeEdges.MAX_SEGMENTS;

    private static float[] points = new float[INITIAL_SEGMENTS * CubeEdges.FLOATS_PER_SEGMENT];
    private static int[] colors = new int[INITIAL_SEGMENTS];
    private static float[] widths = new float[INITIAL_SEGMENTS];
    private static int[] variants = new int[INITIAL_SEGMENTS];
    private static int count;
    /** Some segment of this frame has VARIANT_BLOOM, so draw() also needs the layer. */
    private static boolean bloomSegments;
    private static boolean loggedCollect;
    private static boolean loggedDraw;

    private ChamsWireframe() {}

    /** Start of the level extraction (renderLevel, before extractVisibleEntities): a frame starts with no segments. */
    public static void beginFrame() {
        count = 0;
        bloomSegments = false;
    }

    /** From the submit: poses the model as ModelFeatureRenderer will, then keeps the edges of its drawn cubes. */
    @SuppressWarnings("unchecked")
    public static void collect(Model<?> model, Object state, PoseStack poseStack, ChamsStyle style) {
        try {
            ((Model<Object>) model).setupAnim(state);
            PoseStack stack = new PoseStack();
            stack.last().set(poseStack.last());
            // As in Mio, the wireframe always shows through walls.
            int variant = VARIANT_XQZ | (style.has(ChamsStyle.BLEND) ? VARIANT_BLEND : 0)
                    | (style.has(ChamsStyle.BLOOM) ? VARIANT_BLOOM : 0);
            if ((variant & VARIANT_BLOOM) != 0) bloomSegments = true;
            walk(model.root(), stack, skippedParts(model, style), style.line(), style.lineWidth(), variant);
        } catch (Throwable t) {
            if (!loggedCollect) {
                loggedCollect = true;
                Log.error("Chams wireframe failed to collect a model", t);
            }
        }
    }

    /** ExtraLayer off: the second skin layer, which the Fill and the Shine leave out too. On, every cube has its edges, as in Mio. */
    private static Set<String> skippedParts(Model<?> model, ChamsStyle style) {
        if (style.has(ChamsStyle.EXTRA)) return Set.of();
        if (model instanceof PlayerModel) return PLAYER_OVERLAY_PARTS;
        return model instanceof HumanoidModel ? HUMANOID_OVERLAY_PARTS : Set.of();
    }

    /** The walk of ModelPart.render: {@code visible} hides the part and its children, {@code skipDraw} only its own cubes. */
    private static void walk(ModelPart part, PoseStack stack, Set<String> skipped, int color, float width, int variant) {
        ModelPartAccessor access = (ModelPartAccessor) (Object) part;
        List<ModelPart.Cube> cubes = access.getCubesField();
        Map<String, ModelPart> children = access.getChildrenField();
        if (!part.visible || (cubes.isEmpty() && children.isEmpty())) return;
        stack.pushPose();
        part.translateAndRotate(stack);
        if (!part.skipDraw) {
            Matrix4f pose = stack.last().pose();
            for (ModelPart.Cube cube : cubes) {
                ensureCapacity(count + CubeEdges.MAX_SEGMENTS);
                int written = CubeEdges.edges(cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ,
                        pose, points, count * CubeEdges.FLOATS_PER_SEGMENT);
                Arrays.fill(colors, count, count + written, color);
                Arrays.fill(widths, count, count + written, width);
                Arrays.fill(variants, count, count + written, variant);
                count += written;
            }
        }
        for (Map.Entry<String, ModelPart> child : children.entrySet()) {
            if (skipped.contains(child.getKey()) && atRest(child.getValue())) continue;
            walk(child.getValue(), stack, skipped, color, width, variant);
        }
        stack.popPose();
    }

    /** A skipped part that the animation moved off its parent (the angry enderman's jaw) keeps its edges. */
    private static boolean atRest(ModelPart part) {
        return part.x == 0f && part.y == 0f && part.z == 0f
                && part.xRot == 0f && part.yRot == 0f && part.zRot == 0f
                && part.xScale == 1f && part.yScale == 1f && part.zScale == 1f;
    }

    private static void ensureCapacity(int segments) {
        if (segments <= colors.length) return;
        int capacity = Math.max(segments, colors.length * 2);
        points = Arrays.copyOf(points, capacity * CubeEdges.FLOATS_PER_SEGMENT);
        colors = Arrays.copyOf(colors, capacity);
        widths = Arrays.copyOf(widths, capacity);
        variants = Arrays.copyOf(variants, capacity);
    }

    /** From the Render3DEvent: every collected segment, one batch per pipeline variant; the Bloom ones again into the layer. */
    public static void draw() {
        if (count == 0) return;
        try {
            RenderTarget main = MC.gameRenderer.mainRenderTarget();
            for (int variant = 0; variant < 4; variant++) {
                boolean xqz = (variant & VARIANT_XQZ) != 0;
                boolean additive = (variant & VARIANT_BLEND) != 0;
                drawVariant(variant, VARIANT_XQZ | VARIANT_BLEND, Pipelines.linePipeline(!xqz, additive), main, !xqz);
            }
            if (bloomSegments) {
                RenderTarget layer = ChamsBloom.layer();
                for (int variant = 0; variant < 4; variant++) {
                    boolean xqz = (variant & VARIANT_XQZ) != 0;
                    boolean additive = (variant & VARIANT_BLEND) != 0;
                    drawVariant(variant | VARIANT_BLOOM, VARIANT_XQZ | VARIANT_BLEND | VARIANT_BLOOM,
                            Pipelines.linePipeline(!xqz, additive), layer, !xqz);
                }
            }
        } catch (Throwable t) {
            if (!loggedDraw) {
                loggedDraw = true;
                Log.error("Chams wireframe failed to draw", t);
            }
        } finally {
            count = 0;
            bloomSegments = false;
        }
    }

    /** The segments whose variant, masked by {@code mask}, equals {@code variant}; no batch when none match. */
    private static void drawVariant(int variant, int mask, RenderPipeline pipeline, RenderTarget target, boolean depth) {
        LineRenderer lines = null;
        try {
            for (int s = 0; s < count; s++) {
                if ((variants[s] & mask) != variant) continue;
                if (lines == null) lines = LineRenderer.begin(new PoseStack(), pipeline, target, depth);
                int i = s * CubeEdges.FLOATS_PER_SEGMENT;
                float a = depth ? pullScale(points[i], points[i + 1], points[i + 2]) : 1f;
                float b = depth ? pullScale(points[i + 3], points[i + 4], points[i + 5]) : 1f;
                lines.segment(points[i] * a, points[i + 1] * a, points[i + 2] * a,
                        points[i + 3] * b, points[i + 4] * b, points[i + 5] * b, colors[s], widths[s]);
            }
        } finally {
            if (lines != null) lines.close();
        }
    }

    /** The scale that brings a camera-relative point DEPTH_PULL closer; points within twice that stay put. */
    private static float pullScale(float x, float y, float z) {
        float distance = (float) Math.sqrt(x * x + y * y + z * z);
        return distance > DEPTH_PULL * 2f ? 1f - DEPTH_PULL / distance : 1f;
    }
}
