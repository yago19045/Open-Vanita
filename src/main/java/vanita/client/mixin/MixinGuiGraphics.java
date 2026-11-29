package vanita.client.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.gui.splash.VanitaMenus;
import vanita.client.impl.modules.categories.render.Tooltips;
import vanita.client.impl.modules.categories.render.tooltips.ShulkerBoxItemPreview;

@Mixin(GuiGraphicsExtractor.class)
public abstract class MixinGuiGraphics {

    /** Text in Minecraft's menus uses the menu font (the Font module's, when it is on); see VanitaMenus. */
    @ModifyVariable(method = {
            "text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V",
            "text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V",
            "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)V",
            "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
            "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V",
            "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V",
            "centeredText(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V",
            "centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V",
            "centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)V",
            "textWithWordWrap(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/FormattedText;IIII)I",
            "textWithWordWrap(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/FormattedText;IIIIZ)I",
            "textWithBackdrop(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIII)V",
            "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;Z)V",
            "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;ZZ)V"
    }, at = @At("HEAD"), argsOnly = true)
    private Font vanita$menuFont(Font font) {
        return VanitaMenus.font(font);
    }

    /** Minecraft's widget sprites in the Vanita look while one of its menus is drawn. */
    @Inject(method = "blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V",
            at = @At("HEAD"), cancellable = true)
    private void vanita$menuSprite(RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height, int color,
                                   CallbackInfo ci) {
        if (VanitaMenus.sprite((GuiGraphicsExtractor) (Object) this, sprite, x, y, width, height, color)) ci.cancel();
    }

    @Inject(
            method = "itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemBar(Lnet/minecraft/world/item/ItemStack;II)V")
    )
    private void vanita$renderContainerItemPreview(
            Font font, ItemStack stack, int x, int y, @Nullable String countText, CallbackInfo callback
    ) {
        Tooltips tooltips = Tooltips.INSTANCE;
        if (tooltips == null || !tooltips.isEnabled() || !tooltips.majorityItem.get()) {
            return;
        }
        for (ShulkerBoxItemPreview preview : tooltips.inventoryContainerSnapshots) {
            if (preview.containerStack() != stack || preview.previewStack() == null) {
                continue;
            }
            tooltips.renderItemPreview((GuiGraphicsExtractor) (Object) this, preview.previewStack(), x, y);
            break;
        }
    }
}
