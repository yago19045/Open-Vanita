package vanita.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.gui.font.FontTexture;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.client.FontModule;

import java.util.function.Supplier;

@Mixin(FontTexture.class)
public abstract class MixinFontTexture extends AbstractTexture {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vanita$onInit(Supplier<String> label, GlyphRenderTypes renderTypes, boolean colored, CallbackInfo ci) {
        if (label != null) {
            String name = label.get();
            if (name != null && (name.contains("vanita") || name.contains("custom_"))) {
                boolean aa = FontModule.INSTANCE == null || FontModule.INSTANCE.antiAlias.get();
                if (aa) {
                    this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
                } else {
                    this.sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
                }
                if (!colored) vanita$clear();
            }
        }
    }

    /**
     * A new page's contents are undefined and uploads never touch the gaps between glyphs. The text shader samples a
     * little past a glyph's quad, so anything left there would show as faint lines along its edges.
     */
    @Unique
    private void vanita$clear() {
        try (NativeImage empty = new NativeImage(NativeImage.Format.LUMINANCE, this.texture.getWidth(0), this.texture.getHeight(0), true)) {
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.texture, empty);
        }
    }
}
