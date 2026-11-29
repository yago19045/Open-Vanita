package vanita.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.render.Ambience;
import vanita.client.impl.modules.categories.render.NoRender;
import vanita.client.impl.modules.categories.render.Skybox;

/**
 * Skybox fog, Ambience FogRange and NoRender Fog, which wins. In 26.3 setupFog only builds the FogData, extracted into the camera's state, and renderLevel writes it
 * into the fog uniform buffer later, so the distances are replaced on the returned FogData.
 */
@Mixin(FogRenderer.class)
public class MixinFogRenderer {

    /** Far enough that no fragment ever reaches it; start stays below end so the shader never divides by zero. */
    @Unique
    private static final float VANITA$NO_FOG = 1.0e6f;

    /** Pushes the environmental (water, lava, blindness, nether) and render-distance fog out of reach. Sky and cloud fog stay. */
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void vanita$noFog(Camera camera, int renderDistance, DeltaTracker deltaTracker, float darkness, ClientLevel level, CallbackInfoReturnable<FogData> cir) {
        Skybox.applyFog(cir.getReturnValue());
        Ambience.applyFogRange(cir.getReturnValue(), camera);
        if (!NoRender.hides(m -> m.fog)) return;
        FogData fog = cir.getReturnValue();
        fog.environmentalStart = VANITA$NO_FOG;
        fog.environmentalEnd = VANITA$NO_FOG + 1f;
        fog.renderDistanceStart = VANITA$NO_FOG;
        fog.renderDistanceEnd = VANITA$NO_FOG + 1f;
    }
}
