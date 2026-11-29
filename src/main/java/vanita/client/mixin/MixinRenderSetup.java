package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import vanita.client.impl.modules.categories.render.Glint;

/** Glint: binds the tinted shine texture wherever a render type binds a vanilla glint texture. */
@Mixin(RenderSetup.class)
public class MixinRenderSetup {
    @WrapOperation(method = "prepareTextures", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/TextureManager;getTexture(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/texture/AbstractTexture;"))
    private AbstractTexture vanita$glintTexture(TextureManager manager, Identifier location, Operation<AbstractTexture> original) {
        AbstractTexture glint = Glint.texture(location);
        return glint != null ? glint : original.call(manager, location);
    }
}
