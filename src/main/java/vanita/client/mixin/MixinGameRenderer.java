package vanita.client.mixin;

import vanita.client.impl.util.render.FrameMatrices;
import vanita.client.impl.modules.categories.render.Freecam;
import vanita.client.impl.modules.categories.render.MotionBlur;
import vanita.client.impl.util.render.shader.MotionBlurPass;
import vanita.client.impl.modules.categories.render.NoRender;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Unique;
import org.joml.Matrix4f;
import vanita.client.impl.util.render.shader.HandOutline;
import vanita.client.impl.color.AccentColor;
import vanita.client.impl.gui.GlassBlur;
import vanita.client.impl.gui.LiquidMetal;
import vanita.client.impl.gui.splash.MenuBackdrops;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The render hooks of GameRenderer. The FOV cap and culling FOV are in MixinCamera, the Freecam pick in MixinMinecraft. */
@Mixin(GameRenderer.class)
public abstract class MixinGameRenderer {

    @Shadow @Final private GameRenderState gameRenderState;

    @Shadow
    private void bobHurt(CameraRenderState cameraState, PoseStack poseStack) {}

    @Shadow
    private void bobView(CameraRenderState cameraState, PoseStack poseStack) {}

    /**
     * renderLevel's projection on its way to the GPU (levelProjectionMatrixBuffer.getBuffer, then
     * RenderSystem.setProjectionMatrix): the base perspective times hurt/view bobbing and the nausea/portal warp.
     * That GPU copy cannot be read back, so the Matrix4f is stored here. It is the projection the world is drawn
     * with, so CPU-projected world lines (LineRenderer) stay on the world under every effect.
     */
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"), index = 0)
    private Matrix4f vanita$captureWorldProjection(Matrix4f projection) {
        FrameMatrices.setProjection(projection);
        return projection;
    }

    /**
     * MotionBlur reprojects with the plain perspective, as renderLevel builds it before the bobbing and the nausea
     * warp: otherwise every step of the view bob would blur the screen.
     */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private void vanita$motionBlurProjection(CallbackInfo ci) {
        if (MotionBlur.active()) {
            MotionBlurPass.captureProjection(gameRenderState.levelRenderState.cameraRenderState.projectionMatrix);
        }
    }

    /** The world is finished and the GUI is next: the only moment the main target holds just the world. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
    private void vanita$beforeGuiRender(CallbackInfo ci) {
        AccentColor.tick();
        GlassBlur.renderPending();
        LiquidMetal.renderPending();
        MenuBackdrops.renderPending();
    }

    /** NoRender HurtCam. Also applies to the GUI matrix, which calls bobHurt through the shadow. */
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void vanita$noHurtCam(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
        if (NoRender.hides(m -> m.hurtCam)) ci.cancel();
    }

    /**
     * Before the GUI is extracted: Render2DEvent fires from inside Hud's extraction (see MixinHud) and
     * projects world positions with this matrix, so it has to be captured first. extract() has
     * already extracted the camera this frame, and it does not move again before the GUI.
     */
    @Inject(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"))
    private void vanita$beforeGuiExtract(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
        vanita$captureGuiViewProjection();
    }

    /**
     * Mirrors renderLevel's matrices (projection * hurt/view bobbing, then view rotation) from the state
     * extracted this frame, so 2D overlays sit exactly on the rendered world.
     * Nausea/portal warp is left out: its non-uniform scale would distort the overlays' sizes.
     */
    @Unique
    private void vanita$captureGuiViewProjection() {
        CameraRenderState camera = gameRenderState.levelRenderState.cameraRenderState;
        if (!camera.initialized) return;
        PoseStack bob = new PoseStack();
        bobHurt(camera, bob);
        if (gameRenderState.optionsRenderState.bobView) bobView(camera, bob);
        FrameMatrices.setGuiViewProjection(new Matrix4f(camera.projectionMatrix)
                .mul(bob.last().pose())
                .mul(camera.viewRotationMatrix));
    }

    /** Shader Hands: this renderAllFeatures draws the hand, and the hand's outline geometry follows right after it. */
    @Inject(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures(Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;)V"))
    private void vanita$armHandOutline(CameraRenderState cameraState, PlayerRenderState playerState, GpuTextureView depthTextureView, CallbackInfo ci) {
        HandOutline.armFlush();
    }

    /**
     * The hand's try-with-resources closes the pass first and the frame last, with the view rotation still on the
     * model-view stack: the one spot where a new pass can open and the frame's outline phase still exists.
     */
    @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;close()V"))
    private void vanita$flushHandOutline(FeatureRenderDispatcher.PreparedFrame frame) {
        HandOutline.onHandFeaturesRendered(frame);
        frame.close();
    }

    /** Freecam: the hand is gated on the camera type, not on the camera being detached. */
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void vanita$freecamNoHand(CameraRenderState cameraState, PlayerRenderState playerState, GpuTextureView depthTextureView, CallbackInfo ci) {
        if (Freecam.active()) ci.cancel();
    }
}
