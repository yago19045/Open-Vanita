package vanita.client.mixin;

import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.grim.GrimFakeTick;
import vanita.client.impl.grim.GrimRotation;
import vanita.client.impl.grim.GrimTick;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.combat.AutoCrystal;
import vanita.client.impl.modules.categories.combat.AutoExp;
import vanita.client.impl.modules.categories.combat.AutoMace;
import vanita.client.impl.modules.categories.combat.MaceSpoof;
import vanita.client.impl.modules.categories.movement.FakeFly;
import vanita.client.impl.modules.categories.combat.KillAura;
import vanita.client.impl.modules.categories.combat.PlaceModule;
import vanita.client.impl.modules.categories.movement.Accelerate;
import vanita.client.impl.modules.categories.movement.EntityControl;
import vanita.client.impl.modules.categories.movement.NoSlow;
import vanita.client.impl.modules.categories.movement.ElytraFly;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Shadow;
import vanita.client.impl.modules.categories.movement.Speed;
import vanita.client.impl.modules.categories.movement.Velocity;
import vanita.client.impl.modules.categories.player.Phase;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.TickShift;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public class MixinLocalPlayer {

    /** NoSlow Items: using an item does not slow the move. */
    @ModifyExpressionValue(method = "modifyInput", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"))
    private boolean vanita$noItemSlow(boolean original) {
        return NoSlow.slowedByItem(original);
    }

    /** NoSlow Sneak and Crawl: crouching or crawling does not slow the move. */
    @ModifyExpressionValue(method = "modifyInput", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isMovingSlowly()Z"))
    private boolean vanita$noPoseSlow(boolean original) {
        return NoSlow.slowedByPose(original);
    }

    @Shadow
    private boolean isSlowDueToUsingItem() {
        throw new AssertionError();
    }

    /** NoSlow Items: using an item does not stop the sprint. */
    @Redirect(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSlowDueToUsingItem()Z"))
    private boolean vanita$noItemSprintStop(LocalPlayer self) {
        return NoSlow.slowedByItem(isSlowDueToUsingItem());
    }

    /** Sprint DirectionSpoof: a sprint without W is neither stopped nor kept from starting. */
    @Redirect(method = {"shouldStopRunSprinting", "canStartSprinting"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;hasForwardImpulse()Z"))
    private boolean vanita$spoofedSprint(net.minecraft.client.player.ClientInput input) {
        return input.hasForwardImpulse() || Minecraft.getInstance().player == (Object) this
                && vanita.client.impl.modules.categories.movement.Sprint.sprintsWithoutForward()
                && input.getMoveVector().lengthSquared() > 0;
    }

    /** NoSlow Portals: the open screen stays in a portal. */
    @Redirect(method = "handlePortalTransitionEffect", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;isAllowedInPortal()Z"))
    private boolean vanita$portalScreen(Screen screen) {
        return NoSlow.keepsScreenInPortal() || screen.isAllowedInPortal();
    }

    /** ElytraFly: jumping in the air opens the elytra, right before vanilla looks at the glide. */
    @Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isFallFlying()Z", ordinal = 0))
    private void vanita$elytraTakeoff(CallbackInfo ci) {
        if (Minecraft.getInstance().player == (Object) this) ElytraFly.beforeElytraCheck();
    }

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void vanita$onUpdate(CallbackInfo ci) {
        if (Minecraft.getInstance().player == (Object) this && !TickShift.extra()) {
            Events.post(new UpdateEvent());
            // The AutoCrystal picks its steps and aims now, after Speedmine's break and before the move, so MoveFix
            // moves with the aim the packet will carry.
            AutoCrystal.beforeMove();
            // GrimV3: every module has asked; this tick's rotation locks for the keys, the move and the packet.
            // Phase's pearl aim wins its tick, as in AimArbiter.winner.
            if (AntiCheat.grimV3()) {
                float[] phase = Phase.aim();
                if (phase != null) GrimRotation.request(Phase.INSTANCE, Integer.MAX_VALUE, phase[0], phase[1]);
                GrimRotation.lock();
            } else {
                GrimRotation.reset();
            }
        }
    }

    /**
     * The pongs are out and this tick's movement packet is not: the AutoCrystal's Grim hit and place from last tick
     * go now, as Grim's Post check flags actions sent after the movement packet. In GrimV3 the GrimTick listeners go
     * first.
     */
    @Inject(method = "tick", at = @At("HEAD"))
    private void vanita$beforeTick(CallbackInfo ci) {
        if (Minecraft.getInstance().player == (Object) this && !TickShift.extra()) {
            // The .faketick test goes before anything else can send this tick.
            GrimFakeTick.beforeTick();
            // GrimV3 modules work here, before aiStep and the movement packet (spec 4.2).
            if (AntiCheat.grimV3()) GrimTick.run();
            AutoCrystal.beforeTick();
            AutoMace.preTick();
            FakeFly.preTick();
            MaceSpoof.preTick();
        }
    }

    /** GrimFakeTick: the held tick sends nothing (no input, sprint or movement packet); its aim requests end here. */
    @Inject(method = "sendChanges", at = @At("HEAD"), cancellable = true)
    private void vanita$holdTick(CallbackInfo ci) {
        if (Minecraft.getInstance().player == (Object) this && GrimFakeTick.withholds()) {
            AimArbiter.clear();
            ci.cancel();
        }
    }

    /**
     * End of LocalPlayer.sendChanges (26.3: Minecraft.tick sends the movement packet there, after the player's tick;
     * LocalPlayer.tick TAIL would act before the server has the new position and aim). This tick's movement packet
     * already carries the aim: AutoExp first notes whether its aim went out (before
     * Phase's act can change the winner; its throw goes at the next tick's HEAD, before the movement packet), then
     * Phase's pearl goes now, before the next frame, then KillAura's hit, then the AutoCrystal's hit and place (Grim:
     * at the next tick HEAD), then the PlaceModules' blocks (Surround, AutoTrap...); the aim requests end with the
     * tick.
     */
    @Inject(method = "sendChanges", at = @At("RETURN"))
    private void vanita$afterTick(CallbackInfo ci) {
        if (Minecraft.getInstance().player == (Object) this && !TickShift.extra()) {
            AutoExp.afterTick();
            Phase.afterTick();
            KillAura.afterTick();
            AutoCrystal.afterTick();
            PlaceModule.afterTickAll();
            AimArbiter.clear();
            vanita.client.impl.util.world.OffhandPlacer.afterTick();
        }
    }

    @Inject(method = "sendPosition", at = @At("HEAD"))
    private void vanita$beforeSend(CallbackInfo ci) {
        if (Minecraft.getInstance().player == (Object) this) {
            Events.post(MotionEvent.PRE);
        }
    }

    /** MotionEvent Post: this tick's movement packet is out. */
    @Inject(method = "sendPosition", at = @At("TAIL"))
    private void vanita$afterSend(CallbackInfo ci) {
        if (Minecraft.getInstance().player == (Object) this) {
            Events.post(MotionEvent.POST);
        }
    }

    /**
     * AimArbiter: the movement packet, and the last rotation it remembers, carry the winning aim; the camera and the
     * movement keep the real rotation.
     */
    @Redirect(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getYRot()F"))
    private float vanita$packetYaw(LocalPlayer player) {
        return AimArbiter.yaw(player.getYRot());
    }

    @Redirect(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getXRot()F"))
    private float vanita$packetPitch(LocalPlayer player) {
        return AimArbiter.pitch(player.getXRot());
    }

    /**
     * Speed and Accelerate: the player's own move this tick, rewritten before it happens (Accelerate steps aside
     * while Speed is on), then the MoveEvent listeners. Autojump still sees the real result.
     */
    @ModifyArg(method = "move", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"), index = 1)
    private Vec3 vanita$speed(MoverType type, Vec3 movement) {
        if (type != MoverType.SELF || Minecraft.getInstance().player != (Object) this) return movement;
        return Events.post(new MoveEvent(Phase.move(Accelerate.move(Speed.move(movement))))).movement();
    }

    /** EntityControl HorseJump: every riding jump is a full one. */
    @Inject(method = "getJumpRidingScale", at = @At("RETURN"), cancellable = true)
    private void vanita$horseJump(CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(EntityControl.jumpScale(cir.getReturnValueF()));
    }

    /**
     * Velocity Blocks, and Phase after a throw: the vanilla push out of the block the player is inside is skipped,
     * keeping the phase.
     */
    @Inject(method = "moveTowardsClosestSpace", at = @At("HEAD"), cancellable = true)
    private void vanita$noBlockPush(double x, double z, CallbackInfo ci) {
        if (Velocity.noBlockPush() || Phase.holdsPhase()) ci.cancel();
    }
}
