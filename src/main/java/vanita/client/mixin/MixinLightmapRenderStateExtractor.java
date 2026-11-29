package vanita.client.mixin;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.Ambience;
import vanita.client.impl.modules.categories.render.XRay;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.FullBrightLightmap;
import vanita.client.impl.util.render.Pipelines;

import java.awt.Color;

/**
 * Ambience's Gamma and Screen brightness on the lightmap. The class keeps its name, but in 26.3 the target is
 * Lightmap: render writes the extracted state, in order, into the LightmapInfo uniform buffer (SkyFactor, BlockFactor,
 * NightVisionFactor, DarknessScale, BossOverlayWorldDarkeningFactor, BrightnessFactor, BlockLightTint, SkyLightColor,
 * AmbientColor, NightVisionColor), then draws the lightmap with RenderPipelines.LIGHTMAP. It only does so on the
 * frames the lightmap updates.
 * <p>
 * Gamma: the ambient floor is written into the std140 padding after BrightnessFactor, and the lightmap is drawn with
 * {@link Pipelines#LIGHTMAP_FULLBRIGHT}, whose shader mixes the light towards white by it: Gamma brightens without
 * switching Darkness or boss darkening off.
 * <p>
 * Screen: every factor is 0 and AmbientColor is the chosen colour, so vanilla's shader gives every lightmap texel
 * that colour, like Mio's Screen filling the whole lightmap texture.
 */
@Mixin(Lightmap.class)
public class MixinLightmapRenderStateExtractor {

    @Unique
    private static final String VANITA$PUT_FLOAT = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;";

    /** This lightmap update's brightness mode, decided once before the first write. */
    @Unique
    private static Ambience.Brightness vanita$mode = Ambience.Brightness.None;

    @Unique
    private static boolean vanita$loggedBroken;

    /** The state is extracted again next frame, so Screen's values on it go no further than this write. */
    @Inject(method = "render", at = @At("HEAD"))
    private void vanita$prepare(LightmapRenderState state, CallbackInfo ci) {
        vanita$mode = XRay.fullBright() ? Ambience.Brightness.Gamma : Ambience.brightnessMode();
        if (vanita$mode != Ambience.Brightness.Screen) return;
        state.skyFactor = 0f;
        state.blockFactor = 0f;
        state.nightVisionEffectIntensity = 0f;
        state.darknessEffectScale = 0f;
        state.bossOverlayWorldDarkening = 0f;
        state.brightness = 0f;
        Color c = Ambience.INSTANCE.color.get();
        state.ambientColor = new Vector3f(c.getRed() / 255f, c.getGreen() / 255f, c.getBlue() / 255f);
    }

    /**
     * putFloat ordinal 5 is BrightnessFactor. Under Gamma it becomes {@link FullBrightLightmap#BRIGHTNESS},
     * followed by the ambient floor at offset 24. The next putVec3 aligns to 16 either way, so BlockLightTint and
     * the rest keep their offsets and the buffer size is unchanged.
     */
    @Redirect(method = "render", at = @At(value = "INVOKE", target = VANITA$PUT_FLOAT, ordinal = 5))
    private Std140Builder vanita$brightness(Std140Builder builder, float brightness) {
        if (vanita$mode == Ambience.Brightness.Gamma) {
            return builder.putFloat(FullBrightLightmap.BRIGHTNESS)
                    .putFloat(FullBrightLightmap.ambientFloor(XRay.fullBright() ? 100.0 : Ambience.INSTANCE.gamma.get().doubleValue()));
        }
        return builder.putFloat(brightness);
    }

    /** Gamma's lightmap draws with the shader that reads the floor; vanilla's if it failed to compile. */
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;getCompiledPipeline(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;"))
    private RenderPipeline vanita$pipeline(RenderPipeline pipeline) {
        boolean gamma = vanita$mode == Ambience.Brightness.Gamma && vanita$pipelineReady();
        vanita$mode = Ambience.Brightness.None;
        return gamma ? Pipelines.LIGHTMAP_FULLBRIGHT : pipeline;
    }

    @Unique
    private static boolean vanita$pipelineReady() {
        if (Pipelines.compiles(Pipelines.LIGHTMAP_FULLBRIGHT)) return true;
        if (!vanita$loggedBroken) {
            vanita$loggedBroken = true;
            Log.error("Shader pipeline {} failed to compile, Ambience Gamma falls back to vanilla's lightmap", Pipelines.LIGHTMAP_FULLBRIGHT.getLocation());
        }
        return false;
    }
}
