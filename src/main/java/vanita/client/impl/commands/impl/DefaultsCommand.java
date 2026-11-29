package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.theme.ClientTheme;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.util.chat.ChatUtil;

/** .defaults confirm puts the client back as on the first start; .defaults alone says what it does. */
public class DefaultsCommand extends Command {

    public DefaultsCommand() {
        super("defaults", "Reset the client to its first-start state");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("confirm").executes(c -> reset()))
                .executes(c -> {
                    ChatUtil.sendInfo("defaults", "Turns every module off and puts every setting, bind and the theme back as on the first start. "
                            + "Friends, waypoints and saved configs stay. Type " + ChatFormatting.WHITE + Manager.COMMAND.getPrefix()
                            + "defaults confirm" + ChatFormatting.GRAY + " to do it.");
                    return 1;
                }));
    }

    private static int reset() {
        if (Manager.CONFIG == null || !Manager.CONFIG.resetToDefaults()) {
            ChatUtil.sendError("The defaults are not available yet");
            return 0;
        }
        ClientThemeStore.set(ClientTheme.CUSTOM);
        ChatUtil.sendInfo("defaults", "The client is back to its first-start settings. "
                + ChatFormatting.WHITE + Manager.COMMAND.getPrefix() + "config undo" + ChatFormatting.GRAY + " brings the old ones back.");
        return 1;
    }
}
