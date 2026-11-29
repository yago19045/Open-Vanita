package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.HoneyBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vanita.client.impl.modules.categories.movement.NoSlow;

/** NoSlow Honey: the local player does not slide down honey walls. */
@Mixin(HoneyBlock.class)
public abstract class MixinHoneyBlock {
    @Shadow
    private boolean isSlidingDown(BlockPos pos, Entity entity) {
        throw new AssertionError();
    }

    @Redirect(method = "entityInside", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/HoneyBlock;isSlidingDown(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean vanita$noHoney(HoneyBlock self, BlockPos pos, Entity entity) {
        if (entity == Minecraft.getInstance().player && NoSlow.ignoresHoney()) return false;
        return isSlidingDown(pos, entity);
    }
}
