package vanita.client.mixin;

import vanita.client.impl.modules.categories.movement.Step;
import vanita.client.impl.modules.categories.render.NoRender;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.modules.categories.movement.Sprint;
import vanita.client.impl.util.player.MoveFix;
import vanita.client.impl.grim.GrimMoveSync;
import vanita.client.impl.grim.GrimRotation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.InteractionHand;
import vanita.client.impl.modules.categories.misc.Swing;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.FinishUsingEvent;
import vanita.client.impl.modules.categories.movement.NoSlow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Unique;
import vanita.client.impl.modules.categories.movement.ElytraFly;
import vanita.client.impl.modules.categories.movement.Fireworks;

@Mixin(LivingEntity.class)
public abstract class MixinLivingEntity {

    @Unique
    private float vanita$realPitch = Float.NaN;
    @Unique
    private float vanita$realYaw = Float.NaN;

    /** ElytraFly hides the glide (Packet, GrimDurability); Fireworks FastLaunch glides while swapping the elytra. */
    @Inject(method = "isFallFlying", at = @At("HEAD"), cancellable = true)
    private void vanita$fallFlying(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this != Minecraft.getInstance().player) return;
        if (ElytraFly.hidesFlying()) cir.setReturnValue(false);
        else if (Fireworks.forcesFlying() || ElytraFly.glides()) cir.setReturnValue(true);
    }

    /** ElytraFly Bounce: a stop is answered with a new start. */
    @Inject(method = "isFallFlying", at = @At("RETURN"), cancellable = true)
    private void vanita$recast(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this != Minecraft.getInstance().player) return;
        boolean flying = cir.getReturnValueZ();
        boolean result = ElytraFly.recast(flying);
        if (result != flying) cir.setReturnValue(result);
    }

    /** The glide physics see the real glide, and ElytraFly's pitch (Bounce PitchLock, Boost AutoBoost). */
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void vanita$beforeTravel(Vec3 input, CallbackInfo ci) {
        if ((Object) this != Minecraft.getInstance().player) return;
        // FakeFly: no keys held, no move.
        if (vanita.client.impl.modules.categories.movement.FakeFly.cancelsTravel()) {
            ci.cancel();
            return;
        }
        ElytraFly.beginBypass();
        // AutoMace steers the move with its own aim; the camera stays yours.
        float[] steer = vanita.client.impl.modules.categories.combat.AutoMace.steer();
        if (steer != null) {
            LivingEntity steered = (LivingEntity) (Object) this;
            vanita$realYaw = steered.getYRot();
            vanita$realPitch = steered.getXRot();
            steered.setYRot(steer[0]);
            steered.setXRot(steer[1]);
            return;
        }
        // FakeFly: the glide flies with the rotation the packet carries (towards the keys, at its pitch).
        float[] packetAim = vanita.client.impl.modules.categories.movement.FakeFly.steering() ? AimArbiter.current() : null;
        if (packetAim != null) {
            LivingEntity steered = (LivingEntity) (Object) this;
            vanita$realYaw = steered.getYRot();
            vanita$realPitch = steered.getXRot();
            steered.setYRot(packetAim[0]);
            steered.setXRot(packetAim[1]);
            return;
        }
        float pitch = ElytraFly.physicsPitch();
        LivingEntity self = (LivingEntity) (Object) this;
        vanita$realPitch = Float.isNaN(pitch) ? Float.NaN : self.getXRot();
        if (!Float.isNaN(pitch)) self.setXRot(pitch);
        LocalPlayer player = (LocalPlayer) self;
        // GrimV3 MovementSync: the move goes with the locked rotation; the keys were turned to match (GrimMoveSync).
        if (GrimMoveSync.applies(player)) {
            vanita$realYaw = self.getYRot();
            // The packet decides in GrimV3: the glide uses the locked pitch even over ElytraFly's, as Grim simulates it.
            if (Float.isNaN(vanita$realPitch)) vanita$realPitch = self.getXRot();
            self.setXRot(GrimRotation.lockedPitch());
            if (!GrimMoveSync.keepsSprint()) player.setSprinting(false);
            self.setYRot(GrimRotation.lockedYaw());
            return;
        }
        // MoveFix: the move goes with the aim the movement packet carries, turned to the keys' closest direction.
        float yaw = MoveFix.moveYaw(player);
        vanita$realYaw = Float.isNaN(yaw) ? Float.NaN : self.getYRot();
        if (Float.isNaN(yaw)) return;
        float[] aim = AimArbiter.current();
        if (aim != null && (Sprint.judgesByWalk() ? Sprint.walkNotForward(player, yaw, aim[0]) : MoveFix.sideways(yaw, aim[0]))) {
            player.setSprinting(false);
        }
        self.setYRot(yaw);
    }

    /** MoveFix: the sprint jump's push goes with the same yaw as the move. */
    @Redirect(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F"))
    private float vanita$jumpYaw(LivingEntity self) {
        if (self != Minecraft.getInstance().player) return self.getYRot();
        if (GrimMoveSync.applies((LocalPlayer) self)) return GrimRotation.lockedYaw();
        float yaw = MoveFix.moveYaw((LocalPlayer) self);
        return Float.isNaN(yaw) ? self.getYRot() : yaw;
    }

    @Inject(method = "travel", at = @At("RETURN"))
    private void vanita$afterTravel(Vec3 input, CallbackInfo ci) {
        if ((Object) this != Minecraft.getInstance().player) return;
        if (!Float.isNaN(vanita$realPitch)) ((LivingEntity) (Object) this).setXRot(vanita$realPitch);
        vanita$realPitch = Float.NaN;
        if (!Float.isNaN(vanita$realYaw)) ((LivingEntity) (Object) this).setYRot(vanita$realYaw);
        vanita$realYaw = Float.NaN;
        ElytraFly.endBypass();
    }

    /**
     * Swing: how long a swing takes. 26.3 works the length out once, when the swing starts, from that swing's own
     * animation (1.21.11 read the main hand's every tick).
     */
    @Inject(method = "getModifiedSwingDuration", at = @At("HEAD"), cancellable = true)
    private void vanita$swingDuration(SwingAnimation animation, CallbackInfoReturnable<Integer> cir) {
        int ticks = Swing.duration((LivingEntity) (Object) this, animation.duration());
        if (ticks > 0) cir.setReturnValue(ticks);
    }

    /**
     * Swing: you see Swing's hand swinging, or nothing with Packet. 26.3's swing is local only (the punch packet goes
     * out apart and has no hand), so only what you see changes.
     */
    @Inject(method = "swing", at = @At("HEAD"), cancellable = true)
    private void vanita$swingHand(InteractionHand hand, SwingAnimation animation, boolean updateSelf, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self != Minecraft.getInstance().player || !Swing.changesHand()) return;
        InteractionHand shown = Swing.shownHand(hand);
        if (shown == hand) return;
        cir.setReturnValue(shown != null && self.swing(shown, animation, updateSelf));
    }

    /** FinishUsingEvent: the local player's item, right before it is used up. */
    @Inject(method = "completeUsingItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;finishUsingItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;"))
    private void vanita$finishUsing(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self != Minecraft.getInstance().player) return;
        ItemStack used = self.getUseItem();
        Events.post(new FinishUsingEvent(used.copy()));
    }

    @Inject(method = "maxUpStep", at = @At("HEAD"), cancellable = true)
    private void vanita$applyStep(CallbackInfoReturnable<Float> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self != Minecraft.getInstance().player) return;
        Step step = Step.INSTANCE;
        if (step == null || !step.canStep()) return;
        cir.setReturnValue(step.getStepHeightValue());
    }

    /** NoSlow Ice: the block under the local player is no more slippery than stone. */
    @Redirect(method = "travelInAir", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;getFriction()F"))
    private float vanita$noIce(Block block) {
        float friction = block.getFriction();
        return (Object) this == Minecraft.getInstance().player ? NoSlow.friction(friction) : friction;
    }

    /** The only addParticle in tickEffects is the potion swirl, for every entity including the local player. */
    @Redirect(method = "tickEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void vanita$noEffectParticles(Level level, ParticleOptions particle, double x, double y, double z, double dx, double dy, double dz) {
        if (NoRender.hides(m -> m.potions)) return;
        level.addParticle(particle, x, y, z, dx, dy, dz);
    }
}
