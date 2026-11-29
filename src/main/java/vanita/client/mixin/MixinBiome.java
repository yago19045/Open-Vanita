package vanita.client.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.render.Ambience;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@Mixin(Biome.class)
public class MixinBiome {

    /**
     * Ambience WorldWeather: the chosen precipitation, in biomes that have weather (every biome with Force).
     * Client thread only: in singleplayer the integrated server shares these biomes.
     */
    @Inject(method = "getPrecipitationAt", at = @At("HEAD"), cancellable = true)
    private void vanita$ambienceWeather(BlockPos pos, int seaLevel, CallbackInfoReturnable<Biome.Precipitation> cir) {
        Ambience.Weather weather = Ambience.weatherOverride();
        if (weather == null || !MC.isSameThread()) return;
        if (Ambience.weatherForced() || ((Biome) (Object) this).hasPrecipitation()) cir.setReturnValue(weather.precipitation);
    }
}
