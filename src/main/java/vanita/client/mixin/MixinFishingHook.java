package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.movement.Velocity;

@Mixin(FishingHook.class)
public abstract class MixinFishingHook {

    /** Velocity FishingRod: the reel-in (entity event 31) no longer pulls the local player. */
    @Inject(method = "pullEntity", at = @At("HEAD"), cancellable = true)
    private void vanita$noRodPull(Entity entity, CallbackInfo ci) {
        if (entity == Minecraft.getInstance().player && Velocity.noRodPull()) ci.cancel();
    }
}
