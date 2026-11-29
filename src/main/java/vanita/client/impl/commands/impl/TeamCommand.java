package vanita.client.impl.commands.impl;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import vanita.client.impl.commands.Command;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.management.teams.PartyClient.PartyRoom;
import vanita.client.impl.modules.categories.client.Teams;
import vanita.client.impl.util.chat.ChatUtil;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

public class TeamCommand extends Command {

    public TeamCommand() {
        super("team", "Manage party and rooms", "teams", "party");
    }

    @Override
    public void register(CommandDispatcher<SharedSuggestionProvider> dispatcher, String name) {
        dispatcher.register(LiteralArgumentBuilder.<SharedSuggestionProvider>literal(name)
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("create")
                        .then(builder("room", StringArgumentType.word())
                                .then(builder("password", StringArgumentType.word())
                                        .executes(context -> create(StringArgumentType.getString(context, "room"), StringArgumentType.getString(context, "password"))))
                                .executes(context -> create(StringArgumentType.getString(context, "room"), ""))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("join")
                        .then(builder("room", StringArgumentType.word())
                                .then(builder("password", StringArgumentType.word())
                                        .executes(context -> join(StringArgumentType.getString(context, "room"), StringArgumentType.getString(context, "password"))))
                                .executes(context -> join(StringArgumentType.getString(context, "room"), ""))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("leave")
                        .executes(context -> leave()))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("confirm")
                        .executes(context -> confirm()))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("invite")
                        .then(builder("player", StringArgumentType.word())
                                .executes(context -> invite(StringArgumentType.getString(context, "player")))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("add")
                        .then(builder("player", StringArgumentType.word())
                                .executes(context -> invite(StringArgumentType.getString(context, "player")))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("accept")
                        .then(builder("room", StringArgumentType.word())
                                .executes(context -> accept(StringArgumentType.getString(context, "room")))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("decline")
                        .then(builder("room", StringArgumentType.word())
                                .executes(context -> decline(StringArgumentType.getString(context, "room")))))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("list")
                        .executes(context -> list()))
                .then(LiteralArgumentBuilder.<SharedSuggestionProvider>literal("gui")
                        .executes(context -> openGui()))
                .executes(context -> openGui()));
    }

    private int openGui() {
        MC.schedule(() -> {
            GUIScreen screen = GUIScreen.getInstance();
            screen.showTeams();
            MC.gui.setScreen(screen);
        });
        return 1;
    }

    private int create(String room, String password) {
        if (Teams.INSTANCE == null) return 0;
        ChatUtil.sendInfo("Creating room " + room + "...");
        Teams.INSTANCE.createRoom(room, password, Teams.INSTANCE.shareCoords.get(), res -> {
            if (res.success()) {
                ChatUtil.sendMessage(ChatFormatting.GREEN + "[Teams] " + res.message());
            } else {
                ChatUtil.sendError(res.message());
            }
        });
        return 1;
    }

    private int join(String room, String password) {
        if (Teams.INSTANCE == null) return 0;
        ChatUtil.sendInfo("Joining room " + room + "...");
        Teams.INSTANCE.joinRoom(room, password, res -> {
            if (res.success()) {
                ChatUtil.sendMessage(ChatFormatting.GREEN + "[Teams] " + res.message());
            } else {
                ChatUtil.sendError(res.message());
            }
        });
        return 1;
    }

    private int invite(String player) {
        if (Teams.INSTANCE == null || Teams.INSTANCE.getCurrentRoom() == null) {
            ChatUtil.sendError("You are not in a room/party.");
            return 0;
        }
        ChatUtil.sendInfo("Sending invite to " + player + "...");
        Teams.INSTANCE.invitePlayer(player, res -> {
            if (res.success()) {
                ChatUtil.sendMessage(ChatFormatting.GREEN + "[Teams] " + res.message());
            } else {
                ChatUtil.sendError(res.message());
            }
        });
        return 1;
    }

    private int accept(String room) {
        if (Teams.INSTANCE == null) return 0;
        ChatUtil.sendInfo("Accepting invite for " + room + "...");
        Teams.INSTANCE.acceptInvite(room, res -> {
            if (res.success()) {
                ChatUtil.sendMessage(ChatFormatting.GREEN + "[Teams] " + res.message());
            } else {
                ChatUtil.sendError(res.message());
            }
        });
        return 1;
    }

    private int decline(String room) {
        if (Teams.INSTANCE == null) return 0;
        Teams.INSTANCE.declineInvite(room, res -> {
            ChatUtil.sendInfo("Declined invite for " + room);
        });
        return 1;
    }

    private int leave() {
        if (Teams.INSTANCE == null) return 0;
        Teams.INSTANCE.leaveRoom();
        return 1;
    }

    private int confirm() {
        if (Teams.INSTANCE == null || !Teams.INSTANCE.isPendingConfirmation()) {
            ChatUtil.sendInfo("No coordinate safety confirmation pending.");
            return 0;
        }
        Teams.INSTANCE.confirmSafety();
        return 1;
    }

    private int list() {
        if (Teams.INSTANCE == null || Teams.INSTANCE.getCurrentRoom() == null) {
            ChatUtil.sendInfo("You are not in any room/party.");
            return 1;
        }
        PartyRoom room = Teams.INSTANCE.getCurrentRoom();
        ChatUtil.sendMessage(ChatFormatting.GOLD + "=== Party: " + room.name() + " (Owner: " + room.owner() + ") ===");
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Members: " + ChatFormatting.WHITE + String.join(", ", room.members()));
        ChatUtil.sendMessage(ChatFormatting.GRAY + "Coords Sharing: " + (room.allowCoords() ? ChatFormatting.RED + "ON" : ChatFormatting.GREEN + "OFF"));
        return 1;
    }
}
