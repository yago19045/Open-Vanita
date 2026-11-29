package vanita.client.mixin;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.irc.ClickRoute;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.CommandManager;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.log.Log;

/** A clicked chat command with the client prefix (the IRC's [Accept]) runs here instead of going to the server. */
@Mixin(Screen.class)
public abstract class MixinScreenClickCommand {
    @Inject(method = "clickCommandAction", at = @At("HEAD"), cancellable = true)
    private static void vanita$clientCommand(LocalPlayer player, String command, Screen screen, CallbackInfo ci) {
        String own = ClickRoute.clientCommand(command, Manager.COMMAND.getPrefix());
        if (own == null) return;
        ci.cancel();
        try {
            CommandManager.dispatch(own);
        } catch (CommandSyntaxException e) {
            ChatUtil.sendError(e.getMessage());
        } catch (Exception e) {
            Log.error("Command error", e);
        }
    }
}
