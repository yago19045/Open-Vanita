package vanita.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.render.Ambience;

@Mixin(Level.class)
public class MixinLevel {

    /** Ambience WorldWeather: no rain for Clear and Cherry (a clear sky), full rain otherwise. The client's level only. */
    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void vanita$ambienceRain(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (!((Object) this instanceof ClientLevel)) return;
        Ambience.Weather weather = Ambience.weatherOverride();
        if (weather != null) cir.setReturnValue(weather == Ambience.Weather.Clear || weather == Ambience.Weather.Cherry ? 0f : 1f);
    }
}
