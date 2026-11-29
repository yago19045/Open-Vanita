package vanita.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GlyphRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.FontModule;
import vanita.client.impl.util.render.Pipelines;

@Mixin(GlyphRenderState.class)
public abstract class MixinGlyphRenderState {

    @Shadow
    public abstract TextRenderable renderable();

    /** Glyphs only: the white effect glyph behind underlines is not coverage, and has no margin to sample across. */
    @Inject(method = "pipeline", at = @At("HEAD"), cancellable = true)
    private void vanita$exactCoverageForAntiAliasedFont(CallbackInfoReturnable<RenderPipeline> cir) {
        if (FontModule.INSTANCE == null || !FontModule.INSTANCE.antiAlias.get() || Manager.FONT == null) return;
        TextRenderable textRenderable = this.renderable();
        if (textRenderable != null && textRenderable.guiPipeline() == RenderPipelines.GUI_TEXT_GRAYSCALE
                && Manager.FONT.isCustomTexture(textRenderable.textureView())) {
            cir.setReturnValue(Pipelines.GUI_TEXT_COVERAGE);
        }
    }

    @Inject(method = "textureSetup", at = @At("HEAD"), cancellable = true)
    private void vanita$linearSamplerForAntiAliasedFont(CallbackInfoReturnable<TextureSetup> cir) {
        if (FontModule.INSTANCE != null && FontModule.INSTANCE.antiAlias.get()) {
            TextRenderable textRenderable = this.renderable();
            if (textRenderable != null) {
                GpuTextureView view = textRenderable.textureView();
                if (Manager.FONT != null && Manager.FONT.isCustomTexture(view)) {
                    cir.setReturnValue(TextureSetup.singleTextureWithLightmap(
                            view,
                            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
                    ));
                }
            }
        }
    }
}
