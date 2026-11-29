package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.friends.FriendList;
import vanita.client.impl.util.chat.ChatUtil;

import java.util.List;
import java.util.stream.Stream;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

public class FriendCommand extends Command {
    public FriendCommand() {
        super("friend", "Manage friends", "f");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("add")
                        .then(builder("name", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(onlineStrangers(), b))
                                .executes(context -> add(StringArgumentType.getString(context, "name"))))
                        .executes(context -> usage()))
                .then(removal("remove"))
                .then(removal("del"))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("list")
                        .executes(context -> list()))
                .executes(context -> usage()));
    }

    /** {@code <word> <friend>}: removes the friend. */
    private LiteralArgumentBuilder<SharedSuggestionProvider> removal(String word) {
        return LiteralArgumentBuilder.<SharedSuggestionProvider>literal(word)
                .then(builder("name", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Manager.FRIEND.names().stream(), b))
                        .executes(context -> remove(StringArgumentType.getString(context, "name"))))
                .executes(context -> usage());
    }

    /** Online players that are not friends yet; nothing outside a world. */
    private static Stream<String> onlineStrangers() {
        ClientPacketListener connection = MC.getConnection();
        if (connection == null) return Stream.empty();
        return connection.getOnlinePlayers().stream()
                .map(info -> info.getProfile().name())
                .filter(player -> !Manager.FRIEND.contains(player));
    }

    private int usage() {
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Usage: " + ChatFormatting.WHITE + Manager.COMMAND.getPrefix() + "friend <add|remove|list> [name]");
        return 1;
    }

    private int invalid(String name) {
        ChatUtil.sendError("Invalid name: " + name);
        usage();
        return 0;
    }

    private int add(String name) {
        if (!FriendList.isValidName(name)) return invalid(name);
        if (!Manager.FRIEND.add(name)) {
            ChatUtil.sendError(name + " is already a friend");
            return 0;
        }
        ChatUtil.sendInfo(ChatFormatting.GREEN + "Added friend " + ChatFormatting.WHITE + name);
        return 1;
    }

    private int remove(String name) {
        if (!FriendList.isValidName(name)) return invalid(name);
        if (!Manager.FRIEND.remove(name)) {
            ChatUtil.sendError(name + " is not a friend");
            return 0;
        }
        ChatUtil.sendInfo(ChatFormatting.GREEN + "Removed friend " + ChatFormatting.WHITE + name);
        return 1;
    }

    private int list() {
        List<String> names = Manager.FRIEND.names();
        if (names.isEmpty()) {
            ChatUtil.sendInfo("No friends yet");
            return 1;
        }
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Friends (" + names.size() + "):");
        for (String name : names) ChatUtil.sendMessage("  " + ChatFormatting.WHITE + name);
        return 1;
    }
}
