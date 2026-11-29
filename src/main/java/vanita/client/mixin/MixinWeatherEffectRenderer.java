package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.Ambience;
import vanita.client.impl.modules.categories.render.NoRender;

@Mixin(WeatherEffectRenderer.class)
public class MixinWeatherEffectRenderer {

    /** The private overload, where the classic and the improved transparency paths both draw. */
    @Inject(method = "render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V",
            at = @At("HEAD"), cancellable = true)
    private void vanita$noWeather(WeatherRenderState state, RenderPass renderPass, RenderPipeline pipeline, CallbackInfo ci) {
        if (NoRender.hides(m -> m.weather)) ci.cancel();
    }

    /** Ambience Force: weather columns start below the camera, so roofs no longer keep the rain off. */
    @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
    private int vanita$forceWeather(int height, @Local(argsOnly = true) Vec3 cameraPos, @Local(argsOnly = true) WeatherRenderState state) {
        if (!Ambience.weatherForced()) return height;
        return Mth.floor(cameraPos.y) - state.radius - 1;
    }
}
