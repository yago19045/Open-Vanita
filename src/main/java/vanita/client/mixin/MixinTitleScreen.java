package vanita.client.mixin;

import vanita.client.EntryPoint;
import vanita.client.impl.gui.alts.AltManagerScreen;
import vanita.client.impl.gui.splash.MenuThemeStore;
import vanita.client.impl.gui.splash.TitleLayout;
import vanita.client.impl.gui.splash.TitleScreenStyle;
import vanita.client.impl.modules.categories.client.Management;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public abstract class MixinTitleScreen extends Screen {

    protected MixinTitleScreen(Component title) {
        super(title);
    }

    /** "Alts" in the top-right corner, clear of the vanilla buttons; then the menu theme lays the buttons out. */
    @Inject(method = "init", at = @At("TAIL"))
    private void vanita$addAltsButton(CallbackInfo ci) {
        addRenderableWidget(Button.builder(Component.literal("Alts"),
                b -> minecraft.gui.setScreen(new AltManagerScreen(this))).bounds(width - 54, 4, 50, 20).build());
        TitleLayout.apply(MenuThemeStore.active(), width, height, children());
    }

    /** The deep-blue night sky in place of the panorama. */
    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/TitleScreen;extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V"))
    private void vanita$nightSky(TitleScreen screen, GuiGraphicsExtractor graphics, float a) {
        TitleScreenStyle.background(graphics, width, height);
    }

    /** The Vanita moon and its glow where the Minecraft logo was, or the menu theme's wordmark. */
    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/LogoRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IF)V"))
    private void vanita$moonLogo(LogoRenderer logo, GuiGraphicsExtractor graphics, int screenWidth, float alpha) {
        if (!TitleLayout.drawLogo(graphics, MenuThemeStore.active(), width, height, alpha)) {
            TitleScreenStyle.moon(graphics, width, height, alpha);
        }
    }

    /** No yellow splash text over the moon. */
    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/SplashRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V"))
    private void vanita$noSplash(SplashRenderer splash, GuiGraphicsExtractor graphics, int screenWidth, Font font, float alpha) {
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanita$renderBranding(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        Management mgmt = Management.getInstance();

        if (mgmt == null || !mgmt.isEnabled()) return;

        Font font = Minecraft.getInstance().font;
        String name = EntryPoint.name();
        String version = "v" + EntryPoint.version();

        int themeColor = mgmt.nameColor.get().getRGB();
        int white = mgmt.versionColor.get().getRGB();

        int x = 2;
        int y = 2;

        graphics.text(font, name, x, y, themeColor);
        x += font.width(name) + 3;
        graphics.text(font, version, x, y, white);
    }
}
