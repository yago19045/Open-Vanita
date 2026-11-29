package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.movement.NoSlow;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import vanita.client.impl.modules.categories.movement.ElytraFly;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.categories.movement.EntityControl;
import vanita.client.impl.modules.categories.movement.Step;
import vanita.client.impl.modules.categories.movement.Velocity;

@Mixin(Entity.class)
public abstract class MixinEntity {

    /**
     * Velocity Entities: a collision push that involves the local player does nothing. LivingEntity's override
     * only adds a sleeping check before calling this one, so players and mobs land here too.
     */
    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void vanita$noEntityPush(Entity other, CallbackInfo ci) {
        Entity player = Minecraft.getInstance().player;
        if (player == null || ((Object) this != player && other != player)) return;
        if (Velocity.noEntityPush()) ci.cancel();
    }

    /** ElytraFly Packet and GrimDurability: the client stands while the server glides. FakeFly: you stand while the client glides. */
    @Inject(method = "getPose", at = @At("HEAD"), cancellable = true)
    private void vanita$standing(CallbackInfoReturnable<Pose> cir) {
        if ((Object) this == Minecraft.getInstance().player && (ElytraFly.standing() || vanita.client.impl.modules.categories.movement.FakeFly.standing())) cir.setReturnValue(Pose.STANDING);
    }

    /** NoSlow SoulSand: soul sand and honey keep the local player's speed. LivingEntity and Player call this one. */
    @Inject(method = "getBlockSpeedFactor", at = @At("HEAD"), cancellable = true)
    private void vanita$noSpeedFactor(CallbackInfoReturnable<Float> cir) {
        if ((Object) this == Minecraft.getInstance().player && NoSlow.ignoresSpeedFactor()) cir.setReturnValue(1f);
    }

    /**
     * NoSlow NoSlimeBounce: slime lands the local player like any block. 26.3 bounces in Entity (the block's
     * restitution) instead of SlimeBlock.updateEntityMovementAfterFallOn; with none the fall just stops.
     */
    @Inject(method = "getBlockBounciness", at = @At("HEAD"), cancellable = true)
    private void vanita$noSlimeBounce(Block block, CallbackInfoReturnable<Double> cir) {
        if (block instanceof SlimeBlock && (Object) this == Minecraft.getInstance().player && NoSlow.ignoresSlimeBounce()) cir.setReturnValue(0.0);
    }

    /** EntityControl: the move of what the local player rides. */
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 vanita$vehicleMove(Vec3 movement, MoverType type, Vec3 original) {
        if (type != MoverType.SELF) return movement;
        Entity player = Minecraft.getInstance().player;
        if (player == null || player.getVehicle() != (Object) this) return movement;
        return EntityControl.vehicleMove((Entity) (Object) this, movement);
    }

    /** Step NCP: intercepts the collision vector to send intermediate packets when stepping over blocks */
    @ModifyExpressionValue(
        method = "move",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;")
    )
    private Vec3 vanita$stepCollision(Vec3 collision) {
        if ((Object) this == Minecraft.getInstance().player && collision != null) {
            Step step = Step.INSTANCE;
            if (step != null && step.canStep()) {
                step.onStepCollision((LocalPlayer) (Object) this, collision.y);
            }
        }
        return collision;
    }
}
