package vanita.client.mixin;

import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.modules.categories.misc.BetterChat;
import vanita.client.impl.modules.categories.misc.DiscordNotifs;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.modules.categories.misc.PMSound;

/** BetterChat and PMSound: rewrites new lines, keeps more of them, keeps the chat on reset and slides lines in. */
@Mixin(ChatComponent.class)
public abstract class MixinChatComponent {

    @Shadow @Final private Minecraft minecraft;

    @Shadow
    private int getWidth() {
        throw new AssertionError();
    }

    @Shadow
    private double getScale() {
        throw new AssertionError();
    }

    /** The access the chat is drawing through, while it draws; null otherwise. */
    @Unique private ChatComponent.ChatGraphicsAccess vanita$access;
    @Unique private boolean vanita$open;
    @Unique private GuiMessage.Line vanita$line;
    /** How far the pose is moved for the line being drawn. */
    @Unique private float vanita$x, vanita$y;
    @Unique private boolean vanita$adding;

    @Shadow
    private void addMessage(Component contents, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag) {
        throw new AssertionError();
    }

    /** Every message (player, server and client system) goes through the private addMessage. */
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"), cancellable = true)
    private void vanita$addMessage(Component text, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci) {
        if (vanita$adding) return;
        PMSound.onMessage(text.getString());
        DiscordNotifs.onMessage(text.getString(), ChatUtil.sending());
        BetterChat chat = BetterChat.INSTANCE;
        if (chat == null || !chat.isEnabled()) return;
        Component out = chat.onMessage(text, tag);
        if (out == text) return;
        ci.cancel();
        vanita$adding = true;
        try {
            addMessage(out, signature, source, tag);
        } finally {
            vanita$adding = false;
        }
    }

    @ModifyConstant(method = {"addMessageToDisplayQueue", "addMessageToQueue"}, constant = @Constant(intValue = 100))
    private int vanita$history(int max) {
        return BetterChat.longHistory() ? BetterChat.LONG_HISTORY : max;
    }

    @Inject(method = "clearMessages", at = @At("HEAD"), cancellable = true)
    private void vanita$noReset(boolean history, CallbackInfo ci) {
        if (BetterChat.keepChat()) ci.cancel();
    }

    // ---- Animation: forEachLine picks each line, then its alpha; the pose moves for that line before it is drawn ----

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V", at = @At("HEAD"))
    private void vanita$renderStart(ChatComponent.ChatGraphicsAccess access, int height, int ticks, ChatComponent.DisplayMode mode, CallbackInfo ci) {
        vanita$access = access;
        vanita$open = mode.foreground;
        vanita$x = vanita$y = 0;
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V", at = @At("RETURN"))
    private void vanita$renderEnd(ChatComponent.ChatGraphicsAccess access, int height, int ticks, ChatComponent.DisplayMode mode, CallbackInfo ci) {
        vanita$move(0, 0);
        vanita$access = null;
        vanita$line = null;
    }

    @ModifyVariable(method = "forEachLine", at = @At("STORE"))
    private GuiMessage.Line vanita$pickLine(GuiMessage.Line line) {
        vanita$line = line;
        return line;
    }

    @ModifyVariable(method = "forEachLine", at = @At("STORE"))
    private float vanita$lineAlpha(float alpha) {
        BetterChat chat = BetterChat.INSTANCE;
        GuiMessage.Line line = vanita$line;
        if (vanita$access == null || line == null || chat == null || !chat.animates(vanita$open)) return alpha;
        float width = (float) (getWidth() / getScale()) + 8;
        float lineHeight = (float) (9.0 * (minecraft.options.chatLineSpacing().get() + 1.0));
        vanita$move(chat.lineX(line.addedTime(), width), chat.lineY(line.addedTime(), lineHeight));
        return alpha * chat.lineAlpha(line.addedTime());
    }

    /** The queue notice and the scrollbar are drawn after the lines and must not move with the last one. */
    @Inject(method = "forEachLine", at = @At("RETURN"))
    private void vanita$linesDone(CallbackInfoReturnable<Integer> cir) {
        vanita$move(0, 0);
    }

    @Unique
    private void vanita$move(float x, float y) {
        float dx = x - vanita$x;
        float dy = y - vanita$y;
        if (vanita$access == null || (dx == 0 && dy == 0)) return;
        vanita$access.updatePose(pose -> pose.translate(dx, dy));
        vanita$x = x;
        vanita$y = y;
    }
}
