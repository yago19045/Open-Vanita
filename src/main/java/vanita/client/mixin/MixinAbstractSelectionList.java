package vanita.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.LayoutElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.gui.splash.VanitaMenus;

/** Lists in Minecraft's menus: a light blue glass, fine separators and a rounded blue selection. */
@Mixin(AbstractSelectionList.class)
public abstract class MixinAbstractSelectionList {

    @Inject(method = "extractListBackground", at = @At("HEAD"), cancellable = true)
    private void vanita$listBackground(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!VanitaMenus.active()) return;
        AbstractWidget self = (AbstractWidget) (Object) this;
        VanitaMenus.listBackground(graphics, self.getX(), self.getY(), self.getRight(), self.getBottom());
        ci.cancel();
    }

    @Inject(method = "extractListSeparators", at = @At("HEAD"), cancellable = true)
    private void vanita$listSeparators(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!VanitaMenus.active()) return;
        AbstractWidget self = (AbstractWidget) (Object) this;
        VanitaMenus.listSeparators(graphics, self.getX(), self.getY(), self.getRight(), self.getBottom());
        ci.cancel();
    }

    /** Entry is protected; its bounds come through LayoutElement, which it implements. */
    @Inject(method = "extractSelection", at = @At("HEAD"), cancellable = true)
    private void vanita$selection(GuiGraphicsExtractor graphics, @Coerce LayoutElement entry, int color, CallbackInfo ci) {
        if (!VanitaMenus.active()) return;
        VanitaMenus.selection(graphics, entry.getX(), entry.getY(), entry.getWidth(), entry.getHeight());
        ci.cancel();
    }
}
