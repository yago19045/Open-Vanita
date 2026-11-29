package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.movement.ElytraFly;
import vanita.client.impl.modules.categories.movement.Fireworks;
import vanita.client.impl.util.player.AimArbiter;

@Mixin(FireworkRocketEntity.class)
public abstract class MixinFireworkRocketEntity {
    @Shadow
    private LivingEntity attachedToEntity;

    /** A rocket sees whether you really glide, whatever ElytraFly shows the rest of the client. */
    @Inject(method = "tick", at = @At("HEAD"))
    private void vanita$beforeTick(CallbackInfo ci) {
        ElytraFly.beginBypass();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void vanita$afterTick(CallbackInfo ci) {
        ElytraFly.endBypass();
    }

    /** A rocket pushes you along the look the server has, so a turned packet steers the boost on both sides. */
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 vanita$sentLook(LivingEntity entity) {
        float[] aim = entity == Minecraft.getInstance().player ? AimArbiter.sent() : null;
        return aim == null ? entity.getLookAngle() : Entity.calculateViewVector(aim[1], aim[0]);
    }

    /** Fireworks Boost: the extra push, right after the rocket's own. */
    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", shift = At.Shift.AFTER))
    private void vanita$boost(CallbackInfo ci) {
        Fireworks.afterBoost((FireworkRocketEntity) (Object) this, attachedToEntity);
    }
}
