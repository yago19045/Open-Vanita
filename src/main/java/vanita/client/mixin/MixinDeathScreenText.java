package vanita.client.mixin;

import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.misc.CustomDeathText;

/** CustomDeathText: its line replaces the death message. */
@Mixin(DeathScreen.class)
public class MixinDeathScreenText {
    @Mutable
    @Shadow
    @Final
    private Component causeOfDeath;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vanita$customText(Component message, boolean hardcore, LocalPlayer player, CallbackInfo ci) {
        Component text = CustomDeathText.replacement();
        if (text != null) causeOfDeath = text;
    }
}
