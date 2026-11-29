package vanita.client.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.render.NoRender;

/**
 * NoRender TextureRotations: the seed that turns and picks a block's model (chunk meshes, the breaking overlay and
 * moving pistons all read it) is the same for every position, so textures no longer reveal where they are.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public class MixinBlockStateBase {
    @Inject(method = "getSeed", at = @At("HEAD"), cancellable = true)
    private void vanita$fixedSeed(BlockPos pos, CallbackInfoReturnable<Long> cir) {
        if (NoRender.fixedSeed()) cir.setReturnValue(0L);
    }
}
