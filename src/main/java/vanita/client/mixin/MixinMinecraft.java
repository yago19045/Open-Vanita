package vanita.client.mixin;

import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.TickEvent;
import vanita.client.impl.event.events.TickPostEvent;
import vanita.client.impl.grim.GrimDuplicate;
import vanita.client.impl.grim.GrimFakeTick;
import vanita.client.impl.util.player.TickShift;
import vanita.client.impl.modules.categories.misc.ChestSwap;
import vanita.client.impl.modules.categories.misc.AutoReconnect;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.modules.categories.misc.Reach;
import vanita.client.impl.modules.categories.render.Freecam;
import vanita.client.impl.util.player.HotbarSwap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import vanita.client.impl.modules.categories.player.NoInteract;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MixinMinecraft {

    /** ChestSwap's pending swap (before AutoArmor can take the tick's click), TickEvent for the modules, then a held HotbarSwap goes back once its time is up, then TickShift's extra ticks. */
    @Inject(method = "tick", at = @At("HEAD"))
    private void vanita$onTick(CallbackInfo ci) {
        ChestSwap.tick();
        Events.post(new TickEvent());
        HotbarSwap.tick();
        TickShift.run();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void vanita$afterTick(CallbackInfo ci) {
        Events.post(new TickPostEvent());
    }

    /** Freecam: the crosshair target comes from the flying camera, not the player's eyes. Reach NoEntityTrace: entities give way. */
    @Redirect(method = "pick(F)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;raycastHitResult(FLnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/HitResult;"))
    private HitResult vanita$freecamPick(LocalPlayer player, float partialTicks, Entity cameraEntity) {
        if (Freecam.active()) return Freecam.pick(player);
        return Reach.filterPick(player, player.raycastHitResult(partialTicks, cameraEntity), partialTicks, cameraEntity);
    }

    /** Freecam with Interact off: no swing, no break, no use, no pick block. */
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void vanita$freecamAttack(CallbackInfoReturnable<Boolean> cir) {
        if (Freecam.blocksClicks()) cir.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void vanita$freecamBreak(boolean down, CallbackInfo ci) {
        if (Freecam.blocksClicks()) ci.cancel();
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void vanita$freecamUse(CallbackInfo ci) {
        if (Freecam.blocksClicks() || Reach.liquidPlace()) ci.cancel();
    }

    @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
    private void vanita$freecamPickBlock(CallbackInfo ci) {
        if (Freecam.blocksClicks()) ci.cancel();
    }

    /** Leaving a world, while the player and the level are still there; AutoReconnect keeps the server. */
    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
    private void vanita$onDisconnect(Screen screen, boolean keepResourcePacks, boolean stopSound, CallbackInfo ci) {
        GrimFakeTick.stop();
        GrimDuplicate.reset();
        Minecraft mc = (Minecraft) (Object) this;
        if (mc.getConnection() == null) return;
        AutoReconnect.remember(mc.getCurrentServer());
        Events.post(new DisconnectEvent());
    }

    /** MultiTask: mining goes on while an item is in use. */
    @Redirect(method = "continueAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"))
    private boolean vanita$multiTaskMine(LocalPlayer player) {
        return !MultiTask.active() && player.isUsingItem();
    }

    @Inject(method = "startUseItem", at = @At("HEAD"))
    private void vanita$userClickStart(CallbackInfo ci) {
        NoInteract.userClick(true);
    }

    @Inject(method = "startUseItem", at = @At("RETURN"))
    private void vanita$userClickEnd(CallbackInfo ci) {
        NoInteract.userClick(false);
    }

    /** MultiTask: using an item does not wait for mining to stop. */
    @Redirect(method = "startUseItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;isDestroying()Z"))
    private boolean vanita$multiTaskUse(MultiPlayerGameMode gameMode) {
        return !MultiTask.active() && gameMode.isDestroying();
    }
}
