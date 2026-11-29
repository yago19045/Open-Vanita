package vanita.client.mixin;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.render.XRay;

/** XRay: a visible block draws the faces that touch a hidden block, which vanilla would cull. */
@Mixin(ModelBlockRenderer.class)
public class MixinModelBlockRenderer {

    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private void vanita$xray(BlockAndTintGetter level, BlockState state, Direction direction, BlockPos neighborPos,
                             CallbackInfoReturnable<Boolean> cir) {
        if (XRay.active() && XRay.hides(level.getBlockState(neighborPos))) cir.setReturnValue(true);
    }
}
