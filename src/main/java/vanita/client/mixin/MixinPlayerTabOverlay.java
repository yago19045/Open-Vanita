package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.irc.IrcBadge;
import vanita.client.impl.modules.categories.client.IRC;
import vanita.client.impl.modules.categories.misc.ExtraTab;

import java.util.Comparator;
import java.util.stream.Stream;

/** ExtraTab: scale, latency, heads, highlight and order of the TAB list. */
@Mixin(PlayerTabOverlay.class)
public abstract class MixinPlayerTabOverlay {

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void vanita$scale(GuiGraphicsExtractor graphics, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        float scale = ExtraTab.scaleOf();
        graphics.pose().pushMatrix();
        if (scale != 1f) {
            graphics.pose().translate(width / 2f, 0);
            graphics.pose().scale(scale, scale);
            graphics.pose().translate(-width / 2f, 0);
        }
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void vanita$unscale(GuiGraphicsExtractor graphics, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        graphics.pose().popMatrix();
    }

    /** Text latency needs a wider column than the icon. */
    @ModifyConstant(method = "extractRenderState", constant = @Constant(intValue = 13))
    private int vanita$latencyWidth(int width) {
        return switch (ExtraTab.latencyMode()) {
            case Vanilla -> width;
            case Text -> width + 18;
            case None -> 2;
        };
    }

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;onlineMode()Z"))
    private boolean vanita$heads(ClientPacketListener connection) {
        return ExtraTab.heads() || connection.onlineMode();
    }

    @Inject(method = "extractPingIcon", at = @At("HEAD"), cancellable = true)
    private void vanita$latency(GuiGraphicsExtractor graphics, int width, int x, int y, PlayerInfo info, CallbackInfo ci) {
        ExtraTab.Latency mode = ExtraTab.latencyMode();
        if (mode == ExtraTab.Latency.Vanilla) return;
        ci.cancel();
        if (mode == ExtraTab.Latency.None) return;
        String text = info.getLatency() < 0 ? "?" : info.getLatency() + "ms";
        var font = Minecraft.getInstance().font;
        graphics.text(font, text, x + width - 1 - font.width(text), y, ExtraTab.latencyColor(info.getLatency()));
    }

    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void vanita$highlight(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        Component name = ExtraTab.highlight(info, cir.getReturnValue());
        if (IRC.showsLogo(info.getProfile().id())) name = IrcBadge.prefixed(name);
        cir.setReturnValue(name);
    }

    @Redirect(method = "getPlayerInfos", at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;sorted(Ljava/util/Comparator;)Ljava/util/stream/Stream;"))
    private Stream<PlayerInfo> vanita$sort(Stream<PlayerInfo> stream, Comparator<? super PlayerInfo> vanilla) {
        Comparator<PlayerInfo> order = ExtraTab.comparator();
        return stream.sorted(order != null ? order : vanilla);
    }
}
