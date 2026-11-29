package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.movement.Jesus;

@Mixin(LiquidBlock.class)
public abstract class MixinLiquidBlock {

    /** Jesus Solid: water is a floor for the local player only. */
    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void vanita$jesus(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if (!(context instanceof EntityCollisionContext entity) || entity.getEntity() == null
                || entity.getEntity() != Minecraft.getInstance().player) return;
        VoxelShape shape = Jesus.waterShape(state);
        if (shape != null) cir.setReturnValue(shape);
    }
}
