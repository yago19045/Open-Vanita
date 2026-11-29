package vanita.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LightningBoltRenderer;
import net.minecraft.client.renderer.entity.state.LightningBoltRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import vanita.client.impl.modules.categories.render.Ambience;

@Mixin(LightningBoltRenderer.class)
public abstract class MixinLightningBoltRenderer {

    /**
     * One side of a bolt segment, as vanilla's own quad draws it but in Ambience Lightning's colour: vanilla's has
     * 0.45, 0.45, 0.5, 0.3 written into it.
     */
    private static void vanita$quad(Matrix4fc pose, VertexConsumer buffer, float segmentStartX, float segmentStartZ,
                                    float segmentEndX, float segmentEndZ, int currentSegment, float topRadius, float bottomRadius,
                                    boolean rightXPositive, boolean rightZPositive, boolean leftXPositive, boolean leftZPositive,
                                    float[] rgba) {
        float bottom = currentSegment * 16f;
        float top = (currentSegment + 1) * 16f;
        buffer.addVertex(pose, segmentStartX + (rightXPositive ? bottomRadius : -bottomRadius), bottom,
                segmentStartZ + (rightZPositive ? bottomRadius : -bottomRadius)).setColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        buffer.addVertex(pose, segmentEndX + (rightXPositive ? topRadius : -topRadius), top,
                segmentEndZ + (rightZPositive ? topRadius : -topRadius)).setColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        buffer.addVertex(pose, segmentEndX + (leftXPositive ? topRadius : -topRadius), top,
                segmentEndZ + (leftZPositive ? topRadius : -topRadius)).setColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        buffer.addVertex(pose, segmentStartX + (leftXPositive ? bottomRadius : -bottomRadius), bottom,
                segmentStartZ + (leftZPositive ? bottomRadius : -bottomRadius)).setColor(rgba[0], rgba[1], rgba[2], rgba[3]);
    }

    /**
     * @author Antigravity
     * @reason Remove wide branch passes (p=1, p=2) which cause blue boxes when multiple bolts spawn.
     */
    @Overwrite
    public void submit(LightningBoltRenderState state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, CameraRenderState camera) {
        float[] xOffs = new float[8];
        float[] zOffs = new float[8];
        float xOff = 0.0f;
        float zOff = 0.0f;
        // Seeded as vanilla's own submit does.
        RandomSource random = RandomSource.createThreadLocalInstance(state.seed);
        for (int h = 7; h >= 0; --h) {
            xOffs[h] = xOff;
            zOffs[h] = zOff;
            xOff += (float)(random.nextInt(11) - 5);
            zOff += (float)(random.nextInt(11) - 5);
        }
        float finalXOff = xOff;
        float finalZOff = zOff;
        float[] rgba = Ambience.lightningRgba();
        submitNodeCollector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
            Matrix4f poseMatrix = pose.pose();
            for (int r = 0; r < 4; ++r) {
                RandomSource innerRandom = RandomSource.createThreadLocalInstance(state.seed);
                // Only use p = 0 (the core bolt)
                int hs = 7;
                int ht = 0;
                float xo0 = xOffs[hs] - finalXOff;
                float zo0 = zOffs[hs] - finalZOff;
                for (int h = hs; h >= ht; --h) {
                    float xo1 = xo0;
                    float zo1 = zo0;
                    xo0 += (float)(innerRandom.nextInt(11) - 5);
                    zo0 += (float)(innerRandom.nextInt(11) - 5);
                    float rr1 = 0.1f + (float)r * 0.2f;
                    rr1 *= (float)h * 0.1f + 1.0f;
                    float rr2 = 0.1f + (float)r * 0.2f;
                    rr2 *= ((float)h - 1.0f) * 0.1f + 1.0f;
                    vanita$quad(poseMatrix, buffer, xo0, zo0, xo1, zo1, h, rr1, rr2, false, false, true, false, rgba);
                    vanita$quad(poseMatrix, buffer, xo0, zo0, xo1, zo1, h, rr1, rr2, true, false, true, true, rgba);
                    vanita$quad(poseMatrix, buffer, xo0, zo0, xo1, zo1, h, rr1, rr2, true, true, false, true, rgba);
                    vanita$quad(poseMatrix, buffer, xo0, zo0, xo1, zo1, h, rr1, rr2, false, true, false, false, rgba);
                }
            }
        });
    }
}
