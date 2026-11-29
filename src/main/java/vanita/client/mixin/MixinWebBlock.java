package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vanita.client.impl.modules.categories.movement.NoSlow;

/** NoSlow Web: cobwebs do not hold the local player, as if they were not there. */
@Mixin(WebBlock.class)
public class MixinWebBlock {

    @Redirect(method = "entityInside", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;makeStuckInBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/Vec3;)V"))
    private void vanita$noWeb(Entity entity, BlockState state, Vec3 multiplier) {
        if (entity == Minecraft.getInstance().player && NoSlow.ignoresWebs()) return;
        entity.makeStuckInBlock(state, multiplier);
    }
}
