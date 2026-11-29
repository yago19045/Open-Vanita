package vanita.client.mixin;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.framegraph.FramePass;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.event.events.RenderBlockOutlineEvent;
import vanita.client.impl.modules.categories.render.MotionBlur;
import vanita.client.impl.modules.categories.render.NoRender;
import vanita.client.impl.modules.categories.render.Shader;
import vanita.client.impl.modules.categories.render.Chams;
import vanita.client.impl.util.render.chams.ChamsBloom;
import vanita.client.impl.modules.categories.render.LogoutSpots;
import vanita.client.impl.util.render.chams.PopGhosts;
import vanita.client.impl.util.render.shader.EspShaderRenderer;
import vanita.client.impl.util.render.shader.HandOutline;
import vanita.client.impl.modules.categories.render.Skybox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The render half of the level hooks; the frame's begin and end of extraction are in MixinLevelExtractor. */
@Mixin(LevelRenderer.class)
public abstract class MixinLevelRenderer {

    @Shadow @Final private RenderTarget entityOutlineTarget;

    /**
     * This frame's extracted state. Vanilla guards the clear of entityOutlineTarget and its blit with
     * shouldShowEntityOutlines, while the silhouettes are drawn unconditionally. Without the same guard the ESP
     * would composite a target that was never cleared this frame.
     */
    @Shadow @Final private LevelRenderState levelRenderState;

    /**
     * 26.3 submits the block outline once per frame and sorts it into its phase by the outline's translucency, so
     * one answer covers both of the passes 1.21.11 drew it from.
     */
    @Inject(method = "submitBlockOutline", at = @At("HEAD"), cancellable = true)
    private void vanita$onRenderBlockOutline(PoseStack poseStack, SubmitNodeCollector submitNodeCollector, LevelRenderState levelRenderState, CallbackInfo ci) {
        if (Events.post(new RenderBlockOutlineEvent()).isCancelled()) ci.cancel();
    }

    @Inject(method = "submitBlockEntities", at = @At("HEAD"), cancellable = true)
    private void vanita$noBlockEntities(PoseStack poseStack, LevelRenderState levelRenderState, SubmitNodeCollector submitNodeCollector, CallbackInfo ci) {
        if (NoRender.hides(m -> m.blockEntities)) ci.cancel();
    }

    /** Skybox: the clear colour stays apart from the fog's, which the fog buffer already carries. */
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
    private Vector4f vanita$skyboxBackground(Vector4f clearColor) {
        Skybox.applyClouds(levelRenderState);
        return Skybox.background(clearColor);
    }

    @Shadow @Final private LevelTargetBundle targets;

    /**
     * Skybox's sky shader: a frame pass right after the sky's, over the cleared main target and before the terrain.
     * Added even where vanilla adds no sky pass (a flat sky), which is why this is not on SkyRenderer.render.
     */
    @Inject(method = "addSkyPass", at = @At("RETURN"))
    private void vanita$skyShader(FrameGraphBuilder builder, CameraRenderState camera, GpuBufferSlice fog, CallbackInfo ci) {
        if (!Skybox.shaderActive()) return;
        FramePass pass = builder.addPass("sky_vanita");
        targets.main = pass.readsAndWrites(targets.main);
        pass.executes(Skybox::drawShader);
    }

    /**
     * After the frame graph ran every level pass and
     * before the level's model-view (the camera rotation) is popped: the world projection and view are still bound.
     */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4fStack;popMatrix()Lorg/joml/Matrix4fStack;", shift = At.Shift.BEFORE))
    private void vanita$onRender3D(GraphicsResourceAllocator resourceAllocator, boolean renderOutline, CameraRenderState cameraState, GpuBufferSlice terrainFog, Vector4f fogColor, boolean shouldRenderSky, boolean consistentDepthRequired, CallbackInfo ci) {
        Chams.renderOverlays();
        Events.post(new Render3DEvent(new PoseStack(), levelRenderState.worldPartialTicks));
        // After the 3D overlays, so they blur with the world; the hand is drawn later and stays sharp.
        MotionBlur.onLevelRendered(Minecraft.getInstance().gameRenderer.mainCamera(), cameraState.viewRotationMatrix);
    }

    /**
     * The first addToFrame in render is the entity_outline post chain, reached only when the
     * frame has glowing entities. With the Shader on, it is skipped: the silhouettes stay raw for blitEntityOutline.
     * Only when vanilla would show them: otherwise the target was never cleared this frame.
     */
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/PostChain;addToFrame(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;IILnet/minecraft/client/renderer/PostChain$TargetBundle;)V",
            ordinal = 0))
    private void vanita$shaderSkipsOutlineChain(PostChain chain, FrameGraphBuilder builder, int width, int height, PostChain.TargetBundle targets) {
        if (levelRenderState.shouldShowEntityOutlines && Shader.active() && EspShaderRenderer.ready()) {
            EspShaderRenderer.markPending();
            return;
        }
        chain.addToFrame(builder, width, height, targets);
    }

    @Inject(method = "blitEntityOutline", at = @At("HEAD"), cancellable = true)
    private void vanita$shaderOutline(CallbackInfo ci) {
        HandOutline.resetFrame();
        if (!levelRenderState.shouldShowEntityOutlines || !Shader.active() || !EspShaderRenderer.ready()) {
            // Vanilla runs on and correctly draws nothing while the flag is false.
            EspShaderRenderer.discardPending();
            return;
        }
        ci.cancel();
        EspShaderRenderer.render(this.entityOutlineTarget, Minecraft.getInstance().gameRenderer.mainRenderTarget());
    }

    /**
     * Chams Bloom: the frame's main and transparency passes are closed here, and the frame is still prepared, so the
     * layer's models draw in a pass of their own. Before the outline's guard, which only covers vanilla's own pass.
     */
    @Inject(method = "executeOutline", at = @At("HEAD"))
    private void vanita$chamsBloomLayer(FeatureRenderDispatcher.PreparedFrame featureFrame, CallbackInfo ci) {
        ChamsBloom.drawLayer(featureFrame);
    }

    /** Chams Pop and the models of LogoutSpots: they go through the dispatcher like any entity, after the real ones. */
    @Inject(method = "submitEntities", at = @At("TAIL"))
    private void vanita$popGhosts(PoseStack poseStack, LevelRenderState levelRenderState, SubmitNodeCollector submitNodeCollector, CallbackInfo ci) {
        PopGhosts.submit(poseStack, levelRenderState, submitNodeCollector);
        LogoutSpots.submitModels(levelRenderState, submitNodeCollector);
    }
}
