package vanita.client.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.KeyInputEvent;
import vanita.client.impl.modules.categories.misc.BetterChat;
import vanita.client.impl.util.keyboard.KeyCodes;

@Mixin(KeyboardHandler.class)
public class MixinKeyboardHandler {

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void vanita$onKeyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (window != Minecraft.getInstance().getWindow().handle()) return;
        // Binds are GLFW codes: a key with no GLFW code posts nothing and goes straight to vanilla.
        int key = KeyCodes.toGlfw(event.key());
        if (key == -1) return;
        KeyInputEvent posted = Events.post(new KeyInputEvent(key, event.key(), action, event.modifiers()));
        if (posted.isCancelled()) ci.cancel();
    }

    /** F3+D clears the chat even with BetterChat's NoReset. */
    @Redirect(method = "handleDebugKeys", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;clearMessages(Z)V"))
    private void vanita$clearChat(ChatComponent chat, boolean history) {
        BetterChat.clearing = true;
        try {
            chat.clearMessages(history);
        } finally {
            BetterChat.clearing = false;
        }
    }
}
