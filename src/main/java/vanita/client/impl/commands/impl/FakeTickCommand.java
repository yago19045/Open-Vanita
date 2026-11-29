package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.grim.GrimFakeTick;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.util.chat.ChatUtil;

/** .faketick [rounds] arms GrimFakeTick's test (5 rounds by default); .faketick stop ends it. GrimV3 only. */
public class FakeTickCommand extends Command {

    public FakeTickCommand() {
        super("faketick", "Test Grim's fake tick while standing still");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("stop").executes(c -> {
                    GrimFakeTick.stop();
                    ChatUtil.sendInfo("faketick", "Stopped");
                    return 1;
                }))
                .then(builder("rounds", IntegerArgumentType.integer(1, 100))
                        .executes(c -> start(IntegerArgumentType.getInteger(c, "rounds"))))
                .executes(c -> start(5)));
    }

    private static int start(int rounds) {
        if (!AntiCheat.grimV3()) {
            ChatUtil.sendError("Set the AntiCheat Mode to GrimV3 first");
            return 0;
        }
        GrimFakeTick.arm(rounds);
        ChatUtil.sendInfo("faketick", rounds + " rounds armed: stand still with the combat modules off");
        return 1;
    }
}
