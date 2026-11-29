package vanita.client.mixin;

import net.minecraft.client.renderer.rendertype.TextureTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import vanita.client.impl.modules.categories.render.Glint;

/** Glint's Spread: scales vanilla's glint texture transform. */
@Mixin(TextureTransform.class)
public class MixinTextureTransform {
    @ModifyArg(method = "setupGlintTexturing", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;scale(F)Lorg/joml/Matrix4f;", remap = false))
    private static float vanita$glintSpread(float scale) {
        return scale * Glint.scaleMultiplier();
    }
}
