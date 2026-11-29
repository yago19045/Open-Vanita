package vanita.client.mixin;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.movement.ElytraFly;
import vanita.client.impl.modules.categories.movement.FakeFly;
import vanita.client.impl.modules.categories.movement.Fireworks;

@Mixin(SoundManager.class)
public abstract class MixinSoundManager {
    /** ElytraFly GrimDurability, FakeFly and Fireworks FastLaunch swap the elytra every tick: their armor sounds stay quiet. */
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void vanita$muteSwap(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (sound == null || sound.getIdentifier() == null || !(ElytraFly.mutesEquip() || FakeFly.mutesEquip() || Fireworks.mutesEquip())) return;
        if (sound.getIdentifier().toString().contains("item.armor.equip")) cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
    }
}
