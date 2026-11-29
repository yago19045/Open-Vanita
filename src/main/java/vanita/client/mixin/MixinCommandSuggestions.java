package vanita.client.mixin;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.commands.SharedSuggestionProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.CommandManager;

import java.util.concurrent.CompletableFuture;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Chat suggestions for the client's own commands, as vanilla gives them for "/" commands. */
@Mixin(CommandSuggestions.class)
public abstract class MixinCommandSuggestions {
    @Shadow @Final EditBox input;
    @Shadow boolean keepSuggestions;
    @Shadow private ParseResults<ClientSuggestionProvider> currentParse;
    @Shadow private CompletableFuture<Suggestions> pendingSuggestions;
    @Shadow private CommandSuggestions.SuggestionsList suggestions;
    @Shadow private boolean currentParseIsCommand;
    @Shadow private boolean currentParseIsMessage;

    @Shadow
    private void updateUsageInfo(ParseResults<ClientSuggestionProvider> currentParse, Suggestions suggestions) {
        throw new AssertionError();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Inject(method = "updateCommandInfo", at = @At("HEAD"), cancellable = true)
    private void vanita$clientCommands(CallbackInfo ci) {
        String text = input.getValue();
        String prefix = Manager.COMMAND.getPrefix();
        if (prefix.isEmpty() || !text.startsWith(prefix) || MC.getConnection() == null) return;
        ci.cancel();
        if (!keepSuggestions) {
            input.setSuggestion(null);
            suggestions = null;
        }
        StringReader reader = new StringReader(text);
        reader.setCursor(prefix.length());
        SharedSuggestionProvider source = MC.getConnection().getSuggestionsProvider();
        ParseResults<SharedSuggestionProvider> parse = CommandManager.dispatcher.parse(reader, source);
        currentParse = (ParseResults) parse;
        // A client command is neither a server command nor a chat message: the chat's command and message
        // restrictions (hasAllowedInput) do not apply to it.
        currentParseIsCommand = false;
        currentParseIsMessage = false;
        int cursor = input.getCursorPosition();
        if (cursor >= prefix.length() && (suggestions == null || !keepSuggestions)) {
            CompletableFuture<Suggestions> pending = CommandManager.dispatcher.getCompletionSuggestions(parse, cursor);
            pendingSuggestions = pending;
            pending.thenRun(() -> {
                if (pendingSuggestions == pending && pending.isDone()) updateUsageInfo(currentParse, pending.join());
            });
        }
    }
}
