package vanita.client.mixin;

import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.Ambience;

@Mixin(LightningBolt.class)
public abstract class MixinLightningBolt {
    @Shadow
    private int life;
    @Shadow
    private int flashes;

    @Unique
    private int vanita$age;

    /**
     * Ambience Lightning's Lifetime, on the client only: the bolt is removed once it has lived that many ticks, and
     * kept past the tick vanilla would end it on until then. The bolt itself is untouched, so the strike, its
     * sound and its flashes are vanilla's.
     */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void vanita$lifetime(CallbackInfo ci) {
        int lifetime = Ambience.lightningLifetime();
        if (lifetime < 0) return;
        LightningBolt self = (LightningBolt) (Object) this;
        if (!self.level().isClientSide()) return;
        if (++vanita$age > lifetime) {
            self.discard();
            ci.cancel();
        } else if (life <= 0 && flashes == 0) {
            // Vanilla's next tick would take the last life and discard the bolt.
            ci.cancel();
        }
    }
}
