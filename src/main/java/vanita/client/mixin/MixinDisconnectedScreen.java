package vanita.client.mixin;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.misc.AutoReconnect;

/** AutoReconnect's buttons and countdown. */
@Mixin(DisconnectedScreen.class)
public abstract class MixinDisconnectedScreen extends Screen {
    @Shadow
    @Final
    private LinearLayout layout;

    @Unique
    private Button vanita$autoButton;
    @Unique
    private long vanita$shownAt;

    protected MixinDisconnectedScreen(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/LinearLayout;arrangeElements()V"))
    private void vanita$addButtons(CallbackInfo ci) {
        AutoReconnect module = AutoReconnect.get();
        if (module == null || !AutoReconnect.canReconnect()) return;
        vanita$shownAt = System.currentTimeMillis();
        layout.addChild(Button.builder(Component.literal("Reconnect"), b -> AutoReconnect.reconnect()).width(200).build());
        vanita$autoButton = layout.addChild(Button.builder(vanita$label(module), b -> {
            module.toggle();
            vanita$shownAt = System.currentTimeMillis();
            b.setMessage(vanita$label(module));
        }).width(200).build());
    }

    @Override
    public void tick() {
        AutoReconnect module = AutoReconnect.get();
        if (module == null || vanita$autoButton == null) return;
        vanita$autoButton.setMessage(vanita$label(module));
        if (module.isEnabled() && vanita$left(module) <= 0) AutoReconnect.reconnect();
    }

    @Unique
    private float vanita$left(AutoReconnect module) {
        return Math.max(module.delay.getFloat() - (System.currentTimeMillis() - vanita$shownAt) / 1000f, 0f);
    }

    @Unique
    private Component vanita$label(AutoReconnect module) {
        return Component.literal("AutoReconnect " + (module.isEnabled() ? "§a%.1fs".formatted(vanita$left(module)) : "§cOFF"));
    }
}
