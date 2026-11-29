package vanita.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.Skybox;

/** Skybox: the sky's shape and colour, replaced on the state the sky pass draws from. */
@Mixin(SkyRenderer.class)
public class MixinSkyRenderer {

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void vanita$skybox(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, CallbackInfo ci) {
        Skybox.applySky(state);
    }
}
