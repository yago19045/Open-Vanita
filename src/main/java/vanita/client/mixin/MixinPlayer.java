package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.misc.Reach;
import vanita.client.impl.modules.categories.movement.SafeWalk;
import vanita.client.impl.modules.categories.player.Scaffold;
import vanita.client.impl.modules.categories.movement.Velocity;

@Mixin(Player.class)
public abstract class MixinPlayer {

    /** Velocity Liquids: flowing water and lava stop pushing the local player. */
    @Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void vanita$noLiquidPush(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this == Minecraft.getInstance().player && Velocity.noLiquidPush()) cir.setReturnValue(false);
    }

    /** SafeWalk: the local player stops at edges as if sneaking. */
    @Inject(method = "isStayingOnGroundSurface", at = @At("HEAD"), cancellable = true)
    private void vanita$safeWalk(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this == Minecraft.getInstance().player && (SafeWalk.clipsAtEdges() || Scaffold.clipsAtEdges())) cir.setReturnValue(true);
    }

    /** Reach: the local player's block reach. */
    @Inject(method = "blockInteractionRange", at = @At("HEAD"), cancellable = true)
    private void vanita$blockReach(CallbackInfoReturnable<Double> cir) {
        if ((Object) this != Minecraft.getInstance().player) return;
        double range = Reach.range();
        if (!Double.isNaN(range)) cir.setReturnValue(range);
    }

    /** Reach: the local player's entity reach. */
    @Inject(method = "entityInteractionRange", at = @At("HEAD"), cancellable = true)
    private void vanita$entityReach(CallbackInfoReturnable<Double> cir) {
        if ((Object) this != Minecraft.getInstance().player) return;
        double range = Reach.range();
        if (!Double.isNaN(range)) cir.setReturnValue(range);
    }
}
