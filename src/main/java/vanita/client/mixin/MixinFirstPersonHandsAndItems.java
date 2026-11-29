package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.misc.Swing;

/**
 * Swing Stuck: the main hand keeps its full height. Vanilla drops it on every attack (resetAttackStrengthTicker zeroes
 * the swap ticker) and every use (itemUsed), so with AutoCrystal it sat at the bottom of the screen. Swapping items
 * still dips it, since tick lowers the hand whenever the held item changed.
 */
@Mixin(FirstPersonHandsAndItems.class)
public class MixinFirstPersonHandsAndItems {

    @ModifyExpressionValue(method = "tick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getItemSwapScale(F)F"))
    private float vanita$stuckHeight(float scale) {
        return Swing.keepsHandUp() ? 1.0f : scale;
    }

    @Inject(method = "itemUsed", at = @At("HEAD"), cancellable = true)
    private void vanita$stuckUse(InteractionHand hand, CallbackInfo ci) {
        if (hand == InteractionHand.MAIN_HAND && Swing.keepsHandUp()) ci.cancel();
    }
}
