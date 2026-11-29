package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.world.CityBreakPlan.Mode;
import vanita.client.impl.util.world.CityBreaker;

import java.util.Locale;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Breaks your own surround as an enemy would, to test Blocker and Surround (.citybreak <instant|fast|normal|stop>). Singleplayer. */
public class CityBreakCommand extends Command {

    public CityBreakCommand() {
        super("citybreak", "Breaks your own surround to test Blocker and Surround (singleplayer)");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        LiteralArgumentBuilder<SharedSuggestionProvider> root = LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("stop").executes(c -> stop()))
                .executes(c -> {
                    String p = Manager.COMMAND.getPrefix();
                    ChatUtil.sendMessage(ChatFormatting.GRAY + "Usage: " + ChatFormatting.WHITE + p + "citybreak <instant|fast|normal|stop>");
                    return 1;
                });
        for (Mode mode : Mode.values()) {
            root.then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(mode.name().toLowerCase(Locale.ROOT)).executes(c -> start(mode)));
        }
        dispatcher.register(root);
    }

    private static int start(Mode mode) {
        IntegratedServer server = MC.getSingleplayerServer();
        if (server == null || MC.player == null) {
            ChatUtil.sendError("citybreak only works in singleplayer");
            return 0;
        }
        CityBreaker.start(server, MC.player.getUUID(), mode);
        ChatUtil.sendInfo("citybreak", ChatFormatting.GREEN + "Breaking your surround: " + mode.name());
        return 1;
    }

    private static int stop() {
        IntegratedServer server = MC.getSingleplayerServer();
        if (server == null || !CityBreaker.running()) {
            ChatUtil.sendError("citybreak is not running");
            return 0;
        }
        CityBreaker.stop(server);
        ChatUtil.sendInfo("citybreak", ChatFormatting.RED + "Stopped");
        return 1;
    }
}
