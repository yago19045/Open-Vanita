package vanita.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.IRC;

/** In IRC mode the chat box gets a border in the theme color and "IRC" at its right end. */
@Mixin(ChatScreen.class)
public abstract class MixinChatScreen extends Screen {
    @Shadow
    protected EditBox input;

    protected MixinChatScreen(Component title) {
        super(title);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanita$ircBox(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!IRC.ircMode() || input == null) return;
        int color = (GUI.INSTANCE != null ? GUI.INSTANCE.theme.get().getRGB() : 0xFFA387FF) | 0xFF000000;
        // the box vanilla fills behind the input: from (2, height - 14) to (width - 2, height - 2)
        graphics.outline(2, height - 14, width - 4, 12, color);
        String label = "IRC";
        graphics.text(font, label, width - 4 - font.width(label), input.getY(), color, true);
    }
}
