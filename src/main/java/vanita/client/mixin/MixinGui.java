package vanita.client.mixin;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.player.AutoCraft;

/** 26.3 moved the open screen from Minecraft to Gui: the hooks on setting it live here. */
@Mixin(Gui.class)
public class MixinGui {

    /** AutoCraft FastClose: the crafting table never shows; its menu stays open for the craft. */
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void vanita$hideScreen(Screen screen, CallbackInfo ci) {
        if (AutoCraft.hidesScreen(screen)) ci.cancel();
    }
}
