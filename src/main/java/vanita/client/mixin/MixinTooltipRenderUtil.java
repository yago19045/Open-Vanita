package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import vanita.client.impl.modules.categories.render.Tooltips;

import java.awt.Color;

@Mixin(TooltipRenderUtil.class)
public class MixinTooltipRenderUtil {

    @WrapWithCondition(
            method = "extractTooltipBackground",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V",
                    ordinal = 1
            )
    )
    private static boolean vanita$renderColoredTooltipSprite(
            GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height
    ) {
        Tooltips tooltips = Tooltips.INSTANCE;
        if (tooltips != null && tooltips.isEnabled()) {
            Color tooltipColor = tooltips.getTooltipColor();
            if (tooltipColor != null) {
                graphics.blitSprite(
                        RenderPipelines.GUI_TEXTURED,
                        sprite,
                        x,
                        y,
                        width,
                        height,
                        tooltipColor.getRGB()
                );
                return false;
            }
        }
        return true;
    }
}
