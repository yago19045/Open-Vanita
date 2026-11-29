package vanita.client.mixin;

import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.render.XRay;

/** XRay: a visible fluid draws the faces that touch a hidden block. */
@Mixin(FluidRenderer.class)
public class MixinFluidRenderer {

    @Inject(method = "isFaceOccludedByNeighbor", at = @At("HEAD"), cancellable = true)
    private static void vanita$xray(Direction direction, float height, BlockState neighborState, CallbackInfoReturnable<Boolean> cir) {
        if (XRay.hides(neighborState)) cir.setReturnValue(false);
    }
}
