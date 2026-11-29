package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.movement.NoSlow;

/** NoSlow Slime: walking on slime does not slow the local player (NoSlimeBounce is in MixinEntity). */
@Mixin(SlimeBlock.class)
public class MixinSlimeBlock {

    @Inject(method = "stepOn", at = @At("HEAD"), cancellable = true)
    private void vanita$noSlimeSlow(Level level, BlockPos pos, BlockState state, Entity entity, CallbackInfo ci) {
        if (entity == Minecraft.getInstance().player && NoSlow.ignoresSlime()) ci.cancel();
    }
}
