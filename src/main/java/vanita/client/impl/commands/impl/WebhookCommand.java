package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.misc.DiscordNotifs;
import vanita.client.impl.util.chat.ChatUtil;

/** DiscordNotifs' webhook URL: .webhook set &lt;url&gt;, .webhook clear. */
public class WebhookCommand extends Command {
    public WebhookCommand() {
        super("webhook", "Sets the DiscordNotifs webhook");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("set")
                        .then(builder("url", StringArgumentType.greedyString())
                                .executes(context -> set(StringArgumentType.getString(context, "url").trim())))
                        .executes(context -> usage()))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("clear")
                        .executes(context -> clear()))
                .executes(context -> usage()));
    }

    private int usage() {
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Usage: " + ChatFormatting.WHITE + Manager.COMMAND.getPrefix() + "webhook <set <url>|clear>");
        return 1;
    }

    private int set(String url) {
        if (!url.startsWith("https://")) {
            ChatUtil.sendError("The webhook URL must start with https://");
            return 0;
        }
        if (!DiscordNotifs.setWebhook(url)) {
            ChatUtil.sendError("Could not save the webhook");
            return 0;
        }
        ChatUtil.sendInfo(ChatFormatting.GREEN + "Webhook set");
        return 1;
    }

    private int clear() {
        DiscordNotifs.setWebhook("");
        ChatUtil.sendInfo("Webhook cleared");
        return 1;
    }
}
