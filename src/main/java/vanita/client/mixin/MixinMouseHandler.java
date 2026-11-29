package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.MouseInputEvent;
import vanita.client.impl.modules.categories.render.Freecam;
import vanita.client.impl.modules.categories.render.Freelook;
import vanita.client.impl.util.keyboard.KeyCodes;
import vanita.client.impl.util.player.LookTracker;

@Mixin(MouseHandler.class)
public class MixinMouseHandler {

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void vanita$onButton(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (window != Minecraft.getInstance().getWindow().handle()) return;
        // Binds are GLFW buttons: a button with no GLFW number posts nothing and goes straight to vanilla.
        int button = KeyCodes.mouseToGlfw(info.input());
        if (button == -1) return;
        MouseInputEvent posted = Events.post(new MouseInputEvent(button, action, info.modifiers()));
        if (posted.isCancelled()) ci.cancel();
    }

    /** Freecam and Freelook: the mouse turns their camera instead of the player. */
    @Redirect(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void vanita$cameraTurn(LocalPlayer player, double dx, double dy) {
        if (Freecam.active()) {
            Freecam.turn(dx, dy);
        } else if (Freelook.active()) {
            Freelook.turn(dx, dy);
        } else {
            player.turn(dx, dy);
            LookTracker.turn(player, dx);
        }
    }
}
