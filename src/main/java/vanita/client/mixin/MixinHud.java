package vanita.client.mixin;

import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.categories.render.Crosshair;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.gui.Hud.class)
public class MixinHud {

    /**
     * Render2DEvent draws world overlays (nametags, tracers), so it goes first: under the vanilla
     * HUD and under any open screen, which Gui extracts after the Hud.
     */
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void vanita$render2D(GuiGraphicsExtractor context, DeltaTracker deltaTracker, CallbackInfo ci) {
        Events.post(new Render2DEvent(context, deltaTracker.getGameTimeDeltaPartialTick(true)));
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanita$renderHud(GuiGraphicsExtractor context, DeltaTracker deltaTracker, CallbackInfo ci) {
        Hud.renderAll(context);
    }

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void vanita$cancelCrosshair(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (Crosshair.INSTANCE != null && Crosshair.INSTANCE.isEnabled()) {
            ci.cancel();
        }
    }
}