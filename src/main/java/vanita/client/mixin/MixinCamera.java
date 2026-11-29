package vanita.client.mixin;

import vanita.client.impl.modules.categories.render.AspectRatio;
import vanita.client.impl.modules.categories.render.Freecam;
import vanita.client.impl.modules.categories.render.Freelook;
import vanita.client.impl.modules.categories.render.SmoothCam;
import vanita.client.impl.modules.categories.render.ViewClip;
import vanita.client.impl.modules.categories.render.ViewModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * Camera.alignWithEntity places the camera once per frame (from Camera.update). 26.3 moved the FOV and the culling
 * projection from GameRenderer to the Camera, so their cap lives here too.
 */
@Mixin(Camera.class)
public abstract class MixinCamera {

    /**
     * A perspective projection only exists below 180 degrees; past that the view flips.
     * The slider goes to 200 (MixinOptions), so both projections are capped here.
     */
    @Unique
    private static final float VANITA$MAX_FOV = 179.0f;

    /** The world FOV as the projection receives it. */
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void vanita$capFov(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (cir.getReturnValueF() > VANITA$MAX_FOV) cir.setReturnValue(VANITA$MAX_FOV);
    }

    /** The culling frustum takes the larger of this FOV and the slider's, already in radians. */
    @ModifyArg(method = "createProjectionMatrixForCulling",
            at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;perspective(FFFFZ)Lorg/joml/Matrix4f;"), index = 0)
    private float vanita$capCullingFov(float fovRadians) {
        return Math.min(fovRadians, (float) Math.toRadians(VANITA$MAX_FOV));
    }

    /** Culling frustum aspect ratio matches the stretched screen to prevent entity popping. */
    @ModifyArg(method = "createProjectionMatrixForCulling",
            at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;perspective(FFFFZ)Lorg/joml/Matrix4f;"), index = 1)
    private float vanita$modifyCullingAspect(float aspect) {
        if (AspectRatio.INSTANCE != null && AspectRatio.INSTANCE.isEnabled()) {
            return AspectRatio.INSTANCE.getRatio();
        }
        return aspect;
    }

    /** AspectRatio: stretch or compress the camera's aspect ratio. */
    @ModifyArgs(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setupPerspective(FFFFF)V"))
    private void vanita$aspectRatio(Args args) {
        if (AspectRatio.INSTANCE != null && AspectRatio.INSTANCE.isEnabled()) {
            float height = args.get(4);
            args.set(3, height * AspectRatio.INSTANCE.getRatio());
        }
    }

    /** ViewModel ViewModelFov: the hands get their own FOV. */
    @Inject(method = "calculateHudFov", at = @At("RETURN"), cancellable = true)
    private void vanita$viewModelFov(float partialTicks, CallbackInfoReturnable<Float> cir) {
        ViewModel viewModel = ViewModel.active();
        if (viewModel != null && viewModel.viewModelFov.get()) cir.setReturnValue((float) viewModel.fovAmount.getInt());
    }

    @ModifyArgs(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"))
    private void vanita$onSetup(Args args) {
        ViewClip viewClip = ViewClip.INSTANCE;
        if (viewClip != null && viewClip.isEnabled()) {
            args.set(0, viewClip.range.getFloat());
        }
    }

    @Inject(method = "getMaxZoom", at = @At("HEAD"), cancellable = true)
    private void vanita$onGetMaxZoom(float cameraDist, CallbackInfoReturnable<Float> cir) {
        ViewClip viewClip = ViewClip.INSTANCE;
        if (viewClip != null && viewClip.isEnabled()) {
            cir.setReturnValue(cameraDist);
        }
    }

    @Shadow private boolean detached;

    @Shadow protected abstract void setPosition(Vec3 position);

    @Shadow protected abstract void setPosition(double x, double y, double z);

    @Shadow protected abstract void setRotation(float yRot, float xRot);

    /** Freelook: the camera's rotation, which third person then backs the camera away along. */
    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float vanita$freelookYaw(Entity entity, float partialTicks) {
        return Freelook.active() ? Freelook.yaw() : entity.getViewYRot(partialTicks);
    }

    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float vanita$freelookPitch(Entity entity, float partialTicks) {
        return Freelook.active() ? Freelook.pitch() : entity.getViewXRot(partialTicks);
    }

    /** SmoothCam: the camera (or, in third person, the point it orbits) eases after the eyes. */
    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"))
    private void vanita$smoothCam(Camera camera, double x, double y, double z) {
        Vec3 smoothed = SmoothCam.smooth(camera.entity(), x, y, z);
        if (smoothed == null) setPosition(x, y, z);
        else setPosition(smoothed.x, smoothed.y, smoothed.z);
    }

    /** Freecam: replaces wherever vanilla put the camera; detached so the player is drawn. */
    @Inject(method = "alignWithEntity", at = @At("RETURN"))
    private void vanita$freecam(float partialTicks, CallbackInfo ci) {
        if (!Freecam.active()) return;
        setRotation(Freecam.yaw(), Freecam.pitch());
        setPosition(Freecam.advance());
        this.detached = true;
    }
}
