package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.gui.splash.BootSplash;
import vanita.client.impl.gui.splash.LoadingLogo;

/**
 * Vanita's loading screens. While the game starts (the overlay without a fade in: nothing is behind it yet) it plays
 * Vanita's boot splash instead of the Mojang Studios screen, and holds until that has played. Resource reloads keep
 * vanilla's overlay, its fades and progress bar, with the animated moon on Vanita's dark blue for the logo on red.
 */
@Mixin(LoadingOverlay.class)
public abstract class MixinLoadingOverlay {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private ReloadInstance reload;
    @Shadow @Final private boolean fadeIn;
    @Shadow private long fadeOutStart;

    @Unique
    private boolean vanita$logoDrawn;

    /**
     * The boot overlay, all of it. Once loading is done and the intro has played, tick() sets fadeOutStart (and the
     * title screen is set up): from then the screen is drawn under the splash as it fades. Taking the overlay down
     * at the end of the fade is this method's job, as it is vanilla's.
     */
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void vanita$bootSplash(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        if (fadeIn || !BootSplash.available()) return;
        ci.cancel();
        Screen screen = minecraft.gui.screen();
        if (fadeOutStart > -1L && screen != null) {
            // Without the mouse, as vanilla has it while the overlay still covers the screen.
            screen.extractRenderStateWithTooltipAndSubtitles(graphics, 0, 0, a);
            graphics.nextStratum();
        } else {
            minecraft.gui.hud.extractDeferredSubtitles();
            // Nothing is drawn under the splash: the frame is cleared to its colour, never to black.
            ARGB.setVector4fFromARGB32(minecraft.gameRenderer.gameRenderState().guiRenderState.clearColorOverride,
                    LoadingLogo.BACKGROUND);
        }
        if (BootSplash.extract(graphics, Util.getMillis(), fadeOutStart, reload.getActualProgress())) {
            BootSplash.finish();
            minecraft.gui.setOverlay(null);
        }
    }

    /** The boot overlay starts fading out (and the game sets up the title screen) only once the intro has played. */
    @ModifyReturnValue(method = "isReadyToFadeOut", at = @At("RETURN"))
    private boolean vanita$holdForIntro(boolean ready) {
        return ready && (fadeIn || BootSplash.introPlayed(Util.getMillis()));
    }

    /** Reloads (and a boot without the splash): the background fill and the clear colour behind the overlay. */
    @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Ljava/util/function/IntSupplier;getAsInt()I"))
    private int vanita$background(int original) {
        return LoadingLogo.BACKGROUND;
    }

    /**
     * Reloads: vanilla draws the logo as two halves side by side, each twice as wide as it is tall. The moon goes
     * where the whole logo was centred, the first half drawing it and the second drawing nothing.
     */
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIIIII)V"))
    private void vanita$logo(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier texture, int x, int y, float u, float v,
                             int width, int height, int uWidth, int vHeight, int textureWidth, int textureHeight, int color,
                             Operation<Void> original) {
        if (u < 0.0f) {
            // The left half (its u is pulled back a hair): its right edge is the centre of the logo.
            vanita$logoDrawn = LoadingLogo.draw(graphics, x + width, y + height / 2, height * 2, color);
            if (vanita$logoDrawn) return;
        } else if (vanita$logoDrawn) {
            return;
        }
        original.call(graphics, pipeline, texture, x, y, u, v, width, height, uWidth, vHeight, textureWidth, textureHeight, color);
    }
}
