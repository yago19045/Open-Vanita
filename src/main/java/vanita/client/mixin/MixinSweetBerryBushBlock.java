package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vanita.client.impl.modules.categories.movement.NoSlow;

/** NoSlow BerryBush: berry bushes do not hold the local player. */
@Mixin(SweetBerryBushBlock.class)
public class MixinSweetBerryBushBlock {

    @Redirect(method = "entityInside", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;makeStuckInBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/Vec3;)V"))
    private void vanita$noBerryBush(Entity entity, BlockState state, Vec3 multiplier) {
        if (entity == Minecraft.getInstance().player && NoSlow.ignoresBerryBush()) return;
        entity.makeStuckInBlock(state, multiplier);
    }
}
