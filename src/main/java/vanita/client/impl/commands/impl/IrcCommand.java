package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.gui.games.OnlineMatch;
import vanita.client.impl.irc.IrcClient;
import vanita.client.impl.irc.IrcGames;
import vanita.client.impl.irc.IrcProtocol;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.IRC;
import vanita.client.impl.util.chat.ChatUtil;

import java.util.Comparator;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** {@code .irc} switches the chat between the server and the IRC; {@code online} and {@code ignorar} go with it. */
public class IrcCommand extends Command {
    public IrcCommand() {
        super("irc", "Global Vanita chat");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("online")
                        .executes(context -> online()))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("ignorar")
                        .then(builder("conta", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        IrcClient.INSTANCE.state().users().stream().map(IrcProtocol.IrcUser::conta), b))
                                .executes(context -> ignore(StringArgumentType.getString(context, "conta"))))
                        .executes(context -> usage()))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("desafiar")
                        .then(builder("conta", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        IrcClient.INSTANCE.state().users().stream().map(IrcProtocol.IrcUser::conta), b))
                                .then(builder("jogo", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("xadrez", "sinuca", "pong", "prism"), b))
                                        .then(builder("minutos", IntegerArgumentType.integer(0, 10))
                                                .executes(context -> challenge(StringArgumentType.getString(context, "conta"),
                                                        StringArgumentType.getString(context, "jogo"), IntegerArgumentType.getInteger(context, "minutos"))))
                                        .executes(context -> challenge(StringArgumentType.getString(context, "conta"),
                                                StringArgumentType.getString(context, "jogo"), 0))))
                        .executes(context -> usage()))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("aceitar")
                        .then(builder("id", StringArgumentType.word()).executes(context -> answer(StringArgumentType.getString(context, "id"), true))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("recusar")
                        .then(builder("id", StringArgumentType.word()).executes(context -> answer(StringArgumentType.getString(context, "id"), false))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("partida")
                        .executes(context -> openMatch()))
                .executes(context -> toggle()));
    }

    private int usage() {
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Usage: " + ChatFormatting.WHITE + Manager.COMMAND.getPrefix() + "irc [online|ignorar <conta>|desafiar <conta> <xadrez|sinuca|pong|prism> [5|10]|partida]");
        return 1;
    }

    private int toggle() {
        if (IRC.INSTANCE == null || !IRC.INSTANCE.isEnabled()) {
            ChatUtil.sendError("The IRC module is off");
            return 0;
        }
        IRC.setIrcMode(!IRC.ircMode());
        return 1;
    }

    private int online() {
        if (!IrcClient.INSTANCE.connected()) {
            ChatUtil.sendError("IRC disconnected");
            return 0;
        }
        List<IrcProtocol.IrcUser> users = IrcClient.INSTANCE.state().users().stream()
                .sorted(Comparator.comparing(IrcProtocol.IrcUser::conta, String.CASE_INSENSITIVE_ORDER))
                .toList();
        ChatUtil.sendMessage(ChatFormatting.GRAY + "IRC online (" + users.size() + "):");
        for (IrcProtocol.IrcUser user : users) {
            ChatUtil.sendMessage("  " + ChatFormatting.WHITE + user.conta() + ChatFormatting.GRAY + " (" + user.nick() + ")");
        }
        return 1;
    }

    private int challenge(String conta, String jogo, int minutos) {
        String game = IrcGames.code(jogo);
        if (game == null) {
            ChatUtil.sendError("Games: xadrez, sinuca, pong, prism");
            return 0;
        }
        String clockError = IrcGames.clockError(game, minutos);
        if (clockError != null) {
            ChatUtil.sendError(clockError);
            return 0;
        }
        return IRC.INSTANCE != null && IRC.INSTANCE.challenge(conta, game, minutos) ? 1 : 0;
    }

    private int answer(String id, boolean accept) {
        if (IRC.INSTANCE == null) return 0;
        IRC.INSTANCE.answer(id, accept);
        return 1;
    }

    /** After the chat closes: it would close the GUI too. */
    private int openMatch() {
        if (OnlineMatch.current() == null) {
            ChatUtil.sendError("No match");
            return 0;
        }
        MC.schedule(IRC::openMatch);
        return 1;
    }

    private int ignore(String conta) {
        if (IRC.INSTANCE == null) return 0;
        boolean now = IRC.INSTANCE.toggleIgnored(conta);
        ChatUtil.sendInfo((now ? ChatFormatting.GREEN + "Ignoring " : ChatFormatting.GREEN + "No longer ignoring ")
                + ChatFormatting.WHITE + conta);
        return 1;
    }
}
