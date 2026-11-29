package vanita.client.mixin;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.ElytraOnPlayerSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.movement.ElytraFly;

@Mixin(ElytraOnPlayerSoundInstance.class)
public abstract class MixinElytraOnPlayerSoundInstance extends AbstractTickableSoundInstance {
    protected MixinElytraOnPlayerSoundInstance(SoundEvent sound, SoundSource source, RandomSource random) {
        super(sound, source, random);
    }

    /** ElytraFly MuteElytra: the wind plays silent, and still stops when the glide ends. */
    @Inject(method = "tick", at = @At("RETURN"))
    private void vanita$mute(CallbackInfo ci) {
        if (ElytraFly.muted()) this.volume = 0;
    }
}
