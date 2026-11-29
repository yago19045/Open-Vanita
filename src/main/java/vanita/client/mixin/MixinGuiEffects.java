package vanita.client.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.client.HUD;

/** HUD's Icons: vanilla's potion icons hidden, or moved down out from under the HUD elements. */
@Mixin(Hud.class)
public class MixinGuiEffects {
    @Unique
    private boolean vanita$shifted;

    @Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
    private void vanita$iconsHead(GuiGraphicsExtractor graphics, DeltaTracker tracker, CallbackInfo ci) {
        if (HUD.hidesIcons()) {
            ci.cancel();
            return;
        }
        float shift = HUD.iconShift(graphics);
        vanita$shifted = shift > 0;
        if (vanita$shifted) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(0, shift);
        }
    }

    @Inject(method = "extractEffects", at = @At("RETURN"))
    private void vanita$iconsReturn(GuiGraphicsExtractor graphics, DeltaTracker tracker, CallbackInfo ci) {
        if (vanita$shifted) {
            graphics.pose().popMatrix();
            vanita$shifted = false;
        }
    }
}
