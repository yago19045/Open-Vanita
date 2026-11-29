package vanita.client.mixin;

import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** ChatUtil.sendReplacing: takes a message out of the chat again. */
@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
    /** Every message in the chat, newest first. */
    @Accessor("allMessages")
    List<GuiMessage> vanita$allMessages();

    /** Rebuilds the drawn lines from {@link #vanita$allMessages}. */
    @Invoker("refreshTrimmedMessages")
    void vanita$refreshTrimmedMessages();
}
