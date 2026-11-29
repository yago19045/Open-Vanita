package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.CommandManager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.util.chat.ChatUtil;

/** .prefix <char> changes the command prefix; .prefix alone shows it. Same rule as GUI's Prefix setting. */
public class PrefixCommand extends Command {

    public PrefixCommand() {
        super("prefix", "Change the command prefix");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(builder("prefix", StringArgumentType.greedyString())
                        .executes(c -> set(StringArgumentType.getString(c, "prefix").trim())))
                .executes(c -> {
                    ChatUtil.sendInfo("prefix", "The prefix is " + ChatFormatting.WHITE + Manager.COMMAND.getPrefix());
                    return 1;
                }));
    }

    private static int set(String prefix) {
        String problem = CommandManager.prefixProblem(prefix);
        if (problem != null) {
            ChatUtil.sendError(problem);
            return 0;
        }
        if (GUI.INSTANCE == null) return 0;
        GUI.INSTANCE.prefix.set(prefix);
        ChatUtil.sendInfo("prefix", "The prefix is now " + ChatFormatting.WHITE + prefix);
        return 1;
    }
}
