package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.player.FakePlayer;
import vanita.client.impl.util.chat.ChatUtil;

/** .fakeplayer spawns or removes the FakePlayer; .fakeplayer <name> renames it and spawns it under that name. */
public class FakePlayerCommand extends Command {

    /** A player name holds at most 16 characters. */
    private static final int MAX_NAME = 16;

    public FakePlayerCommand() {
        super("fakeplayer", "Toggle the FakePlayer, or rename it");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(builder("name", StringArgumentType.word())
                        .executes(c -> rename(StringArgumentType.getString(c, "name"))))
                .executes(c -> toggle()));
    }

    private static int toggle() {
        FakePlayer module = Manager.MODULE.get(FakePlayer.class);
        if (module == null) return 0;
        module.toggle();
        return 1;
    }

    private static int rename(String name) {
        FakePlayer module = Manager.MODULE.get(FakePlayer.class);
        if (module == null) return 0;
        if (name.length() > MAX_NAME) {
            ChatUtil.sendError("A name holds at most " + MAX_NAME + " characters");
            return 0;
        }
        module.name.set(name);
        // A spawned fake player keeps the name it was made with, so it is spawned again under the new one.
        if (module.isEnabled()) module.disable();
        module.enable();
        ChatUtil.sendInfo("fakeplayer", "Spawned as " + ChatFormatting.WHITE + name);
        return 1;
    }
}
