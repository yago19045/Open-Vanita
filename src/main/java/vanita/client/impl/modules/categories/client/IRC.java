package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import vanita.client.impl.event.events.KeyInputEvent;
import vanita.client.impl.event.events.MouseInputEvent;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.gui.games.ChessOnline;
import vanita.client.impl.gui.games.OnlineMatch;
import vanita.client.impl.irc.ChatRoute;
import vanita.client.impl.irc.HelloRepair;
import vanita.client.impl.irc.IrcClient;
import vanita.client.impl.irc.IrcGames;
import vanita.client.impl.irc.IrcHistory;
import vanita.client.impl.irc.IrcNick;
import vanita.client.impl.irc.IrcProtocol;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BindSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.SetSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.keyboard.Keybinding;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Global chat between everyone on Vanita, and the moon on the nametags of who is online. */
@AutoService(Module.class)
public class IRC extends Module {
    public static IRC INSTANCE;
    private static final int TAG_COLOR = 0xB48CF0;
    /** As many as the hub's history. */
    private static final int MAX_PENDING = 40;

    public final StringSetting prefix = str("Prefix", "Messages starting with it go to the IRC", "#");
    public final BindSetting toggle = bind("Toggle", "Switches the chat between the server and the IRC", Keybinding.NONE_CODE);
    public final BooleanSetting logo = bool("Logo", "The Vanita moon on the nametags and Tab of who is online", true);
    public final BooleanSetting showMine = bool("ShowMine", "Others see the moon on your nametag", true);
    public final BooleanSetting mentions = bool("Mentions", "Highlights and plays a sound when someone writes your name", true);
    /** Accounts whose IRC lines are hidden; set with {@code .irc ignorar}, lower case. */
    public final SetSetting<String> ignored = register(new SetSetting<>("Ignored", "Accounts whose IRC messages are hidden",
            () -> false, String.class, Set.of()));

    private static boolean ircMode;

    /** Newest line shown this game session, so a reconnect's history does not repeat it. */
    private long lastShownTime = IrcHistory.NONE_SHOWN;
    /** The next hello is this connection's first: after it, a live match is checked with the hub. */
    private boolean resyncPending;
    /** What the last hello of this connection said; a change sends a new one. */
    private UUID helloProfile;
    private String helloName;
    private boolean helloShowMine;
    private boolean helloSent;
    private final HelloRepair repair = new HelloRepair();
    /**
     * The connection starts on the next tick, not in onEnable: the constructor enables the module before
     * Manager.init loads the config, and on the game thread MC.execute would run the start right there. By the first
     * tick the config has spoken, so a user who turned IRC off never connects.
     */
    private boolean startPending;
    /** The notice of a close that ends the reconnects, kept until there is a chat to show it in. */
    private String pendingNotice;
    /** Lines that came while there was no world to show them in (the history at the title screen). */
    private final Deque<IrcProtocol.ChatLine> pendingLines = new ArrayDeque<>();
    /** Invites and the match on the hub. */
    private final IrcGames games = new IrcGames();

    public IRC() {
        super("IRC", "Global chat with everyone on Vanita, and the moon on their nametags", Category.CLIENT);
        INSTANCE = this;
        ClientSendMessageEvents.ALLOW_CHAT.register(IRC::onTyped);
        listen(KeyInputEvent.class, event -> {
            if (event.action() == InputConstants.PRESS) onBind(Keybinding.ofKey(event.key()).code());
        });
        listen(MouseInputEvent.class, event -> {
            if (event.action() == InputConstants.PRESS) onBind(Keybinding.ofMouse(event.button()).code());
        });
        enable();
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    public void onEnable() {
        helloSent = false;
        IrcClient.INSTANCE.listen(this::onMessage, this::opened, this::onFinalClose);
        startPending = true;
    }

    @Override
    public void onDisable() {
        startPending = false;
        IrcClient.INSTANCE.stop();
        pendingLines.clear();
        // the match does not end for the opponent here: the hub lets them wait 30 s, as for a drop
        games.clear();
        helloSent = false;
        ircMode = false;
    }

    @Override
    public void onTick() {
        if (startPending) {
            startPending = false;
            IrcClient.INSTANCE.start();
        }
        if (pendingNotice != null && MC.player != null) {
            ChatUtil.sendError(pendingNotice);
            pendingNotice = null;
        }
        while (MC.player != null && !pendingLines.isEmpty()) print(pendingLines.poll(), false);
        tickMatch();
        if (!IrcClient.INSTANCE.connected()) return;
        if (!helloSent) {
            hello();
            return;
        }
        if (!Objects.equals(MC.getUser().getProfileId(), helloProfile) || !Objects.equals(MC.getUser().getName(), helloName)
                || showMine.get() != helloShowMine) {
            hello();
        }
    }

    public static boolean ircMode() {
        return ircMode && INSTANCE != null && INSTANCE.isEnabled();
    }

    public static void setIrcMode(boolean on) {
        ircMode = on;
        ChatUtil.sendInfo("Chat: " + (on ? ChatFormatting.LIGHT_PURPLE + "IRC" : ChatFormatting.WHITE + "Server"));
    }

    /** The moon goes on {@code uuid}'s nametag. */
    public static boolean showsLogo(UUID uuid) {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.logo.get() && IrcClient.INSTANCE.state().hasUuid(uuid);
    }

    public boolean isIgnored(String conta) {
        return conta != null && ignored.contains(conta.toLowerCase(Locale.ROOT));
    }

    /** Ignores {@code conta}, or stops ignoring it; true when it is ignored now. */
    public boolean toggleIgnored(String conta) {
        String key = conta.toLowerCase(Locale.ROOT);
        if (ignored.remove(key)) return false;
        ignored.add(key);
        return true;
    }

    /** Sends a challenge; false (with the reason in chat) when it cannot go. */
    public boolean challenge(String conta, String game, int clock) {
        if (!isEnabled() || !IrcClient.INSTANCE.connected()) {
            ChatUtil.sendError("IRC disconnected");
            return false;
        }
        if (conta.equalsIgnoreCase(IrcClient.INSTANCE.conta())) {
            ChatUtil.sendError("You cannot challenge yourself");
            return false;
        }
        // the account name as the online list has it, not as it was typed
        String target = IrcClient.INSTANCE.state().users().stream().map(IrcProtocol.IrcUser::conta)
                .filter(c -> c.equalsIgnoreCase(conta)).findFirst().orElse(null);
        if (target == null) {
            ChatUtil.sendError(conta + " is not online");
            return false;
        }
        if (OnlineMatch.current() != null && OnlineMatch.current().ending() == OnlineMatch.Ending.NONE) {
            ChatUtil.sendError("Finish your match first");
            return false;
        }
        if (!IrcClient.INSTANCE.send(IrcProtocol.invite(target, game, clock))) {
            ChatUtil.sendError("IRC disconnected");
            return false;
        }
        ChatUtil.sendInfo("Challenge sent to " + target);
        return true;
    }

    public void answer(String id, boolean accept) {
        IrcGames.Received invite = games.take(id, System.currentTimeMillis());
        if (invite == null) {
            ChatUtil.sendError("That challenge is gone");
            return;
        }
        if (!IrcClient.INSTANCE.send(IrcProtocol.answer(id, accept))) ChatUtil.sendError("IRC disconnected");
        else if (!accept) ChatUtil.sendInfo("Declined " + invite.from());
    }

    /** A move or sync of the current match. */
    public void sendGame(JsonObject data) {
        IrcGames.Match match = games.match();
        if (match != null && data != null) IrcClient.INSTANCE.send(IrcProtocol.game(match.id(), data));
    }

    /** Leaves the current match: the opponent wins. */
    public void leaveMatch() {
        OnlineMatch match = OnlineMatch.current();
        if (match != null) match.end(OnlineMatch.Ending.RESIGNED, System.currentTimeMillis());
        finishMatch();
    }

    /** The match ended here (board, clock, well, score or leave): free it on the hub, which tells the opponent. */
    public void finishMatch() {
        finishMatch(true);
    }

    /**
     * {@code tellDesync}: a desync found here is told first, so the opponent does not read the leave as a win; one
     * the opponent told is not told back.
     */
    private void finishMatch(boolean tellDesync) {
        IrcGames.Match match = games.match();
        OnlineMatch current = OnlineMatch.current();
        boolean mine = match != null && current != null && current.id().equals(match.id());
        boolean desync = mine && current.ending() == OnlineMatch.Ending.DESYNC;
        if (desync && tellDesync) IrcClient.INSTANCE.send(IrcProtocol.game(match.id(), OnlineMatch.desyncNotice()));
        if (match != null && !IrcClient.INSTANCE.send(IrcProtocol.leave(match.id()))) {
            // a drop: kept apart from OnlineMatch.current, which closing the GUI clears; sent when the match resumes
            JsonObject notice = mine && (tellDesync || !desync) ? current.endingNotice(System.currentTimeMillis()) : null;
            games.rememberUnsentLeave(match.id(), notice);
        }
        games.clear();
    }

    public int awaySecondsLeft() {
        return games.awaySecondsLeft(System.currentTimeMillis());
    }

    /**
     * Opens the GUI on the match, unless another screen (an inventory...) is up: then a chat button does. From a typed
     * command, call it on the next tick: the closing chat would close the GUI too.
     */
    public static void openMatch() {
        GUIScreen gui = GUIScreen.getInstance();
        gui.showOnlineGame();
        Screen screen = MC.gui.screen();
        if (screen == gui) return;
        if (screen == null || screen instanceof ChatScreen) {
            MC.gui.setScreen(gui);
            return;
        }
        ChatUtil.sendSilentMessage(Component.literal("[IRC] ").withColor(TAG_COLOR)
                .append(Component.literal("Your match started ").withStyle(ChatFormatting.GRAY))
                .append(button("[Open]", ChatFormatting.AQUA, "irc partida", "Open the match")));
    }

    private static MutableComponent button(String label, ChatFormatting color, String command, String hover) {
        String run = Manager.COMMAND.getPrefix() + command;
        return Component.literal(label).withStyle(style -> style.withColor(color).withBold(true)
                .withClickEvent(new ClickEvent.RunCommand(run))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }

    private String prefixText() {
        return prefix.get();
    }

    private void onBind(int code) {
        if (toggle.getKey() == Keybinding.NONE_CODE || code != toggle.getKey() || MC.gui.screen() != null) return;
        setIrcMode(!ircMode());
    }

    private void opened() {
        repair.opened();
        resyncPending = true;
        hello();
    }

    /**
     * On open, again when the Minecraft account or ShowMine changes, and once more when the hub seems to have missed
     * it: later hellos cost a rate-limit token.
     */
    private void hello() {
        UUID profile = MC.getUser().getProfileId();
        String name = MC.getUser().getName();
        boolean mine = showMine.get();
        if (!IrcClient.INSTANCE.send(IrcProtocol.hello(mine ? profile : null, IrcNick.clean(name)))) return;
        repair.sentHello();
        helloProfile = profile;
        helloName = name;
        helloShowMine = mine;
        helloSent = true;
        if (resyncPending) {
            resyncPending = false;
            resyncLive();
        }
    }

    /**
     * A match still live here after a reconnect: a sync, so the opponent compares, or a hub that no longer holds it
     * answers {@code end gone}.
     */
    private void resyncLive() {
        OnlineMatch current = OnlineMatch.current();
        if (current == null || current.ending() != OnlineMatch.Ending.NONE) return;
        IrcGames.Match match = games.match();
        if (match != null && !match.id().equals(current.id())) return;
        IrcClient.INSTANCE.send(IrcProtocol.game(current.id(), current.sync(System.currentTimeMillis())));
    }

    private void onFinalClose(int code) {
        helloSent = false;
        pendingNotice = switch (code) {
            case IrcClient.CLOSE_BANNED -> "IRC: banned";
            case IrcClient.HANDSHAKE_FORBIDDEN -> "IRC: license not allowed";
            default -> "IRC: connected from another client (toggle IRC to reconnect)";
        };
    }

    private static boolean onTyped(String message) {
        if (INSTANCE == null || !INSTANCE.isEnabled()) return true;
        ChatRoute.Decision decision = ChatRoute.decide(message, INSTANCE.prefixText(), Manager.COMMAND.getPrefix(), ircMode());
        if (!decision.irc()) return true;
        if (decision.text().isEmpty()) return false;
        if (IrcClient.INSTANCE.send(IrcProtocol.chat(decision.text()))) INSTANCE.repair.sentChat();
        else ChatUtil.sendError("IRC disconnected");
        return false;
    }

    private void onMessage(IrcProtocol.Incoming message) {
        switch (message) {
            case IrcProtocol.History history -> IrcHistory.unseen(history.messages(), lastShownTime).forEach(line -> show(line, false));
            case IrcProtocol.Chat chat -> show(chat.line(), true);
            case IrcProtocol.Error error -> {
                // a seat whose hello never arrived refuses every chat: send the hello again, on the next tick
                if (error.code().equals("bad_message") && repair.badMessage()) helloSent = false;
                ChatUtil.sendError(switch (error.code()) {
                    case "rate_limited" -> "IRC: slow down";
                    case "muted" -> "IRC: you are muted";
                    case "busy" -> "IRC: that player is in a match";
                    case "offline" -> "IRC: that player is not online";
                    case "no_invite" -> "IRC: that challenge is gone";
                    default -> "IRC: message refused";
                });
            }
            case IrcProtocol.Invite invite -> invited(invite);
            case IrcProtocol.Start start -> started(start);
            case IrcProtocol.GameData data -> gameData(data);
            case IrcProtocol.End end -> ended(end);
            case IrcProtocol.Wait wait -> games.waiting(wait, System.currentTimeMillis());
            default -> {
            }
        }
    }

    private void invited(IrcProtocol.Invite invite) {
        if (isIgnored(invite.from()) || MC.player == null) return; // it expires on its own
        games.invited(invite, System.currentTimeMillis());
        String clock = invite.clock() > 0 ? " (" + invite.clock() + " min)" : "";
        ChatUtil.sendSilentMessage(Component.literal("[IRC] ").withColor(TAG_COLOR)
                .append(Component.literal(invite.from()).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" challenges you to " + IrcGames.title(invite.game()) + clock + " ").withStyle(ChatFormatting.GRAY))
                .append(button("[Accept]", ChatFormatting.GREEN, "irc aceitar " + invite.id(), "Play " + invite.from()))
                .append(Component.literal(" "))
                .append(button("[Decline]", ChatFormatting.RED, "irc recusar " + invite.id(), "Decline")));
        if (mentions.get()) MC.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f));
    }

    private void started(IrcProtocol.Start start) {
        games.started(start);
        long now = System.currentTimeMillis();
        IrcGames.UnsentLeave unsent = games.takeUnsentLeave(start.id());
        if (unsent != null) {
            // it ended here and the leave was lost in a drop: tell the opponent again and free it, without a new board
            if (unsent.notice() != null) IrcClient.INSTANCE.send(IrcProtocol.game(start.id(), unsent.notice()));
            if (!IrcClient.INSTANCE.send(IrcProtocol.leave(start.id()))) games.rememberUnsentLeave(start.id(), unsent.notice());
            games.clear();
            return;
        }
        OnlineMatch current = OnlineMatch.current();
        boolean same = current != null && current.id().equals(start.id());
        if (same && current.ending() != OnlineMatch.Ending.NONE) {
            // it ended here during a drop (own flag, resign, a lost well): the notice and the leave were lost, so the
            // hub still holds the match and the opponent waits; tell them again and free it (a desync is told by
            // finishMatch itself)
            if (current.ending() != OnlineMatch.Ending.DESYNC) sendGame(current.endingNotice(now));
            finishMatch();
            return;
        }
        if (!same) {
            OnlineMatch match = OnlineMatch.create(start.game(), start.id(), start.opponent(), start.host(), start.clock(), now);
            if (match == null) {
                // a game this version does not know: free it, the opponent wins nothing
                finishMatch();
                return;
            }
            OnlineMatch.begin(match);
            // the host's rack or seed; on a resume the sync below asks for what is missing
            if (match.host() && !start.resume()) sendGame(match.opening());
        }
        if (start.resume()) {
            // back after a drop (or on a new login): compare, or ask for what this side lacks
            sendGame(OnlineMatch.current().sync(now));
            if (same) return;
        }
        openMatch();
    }

    private void gameData(IrcProtocol.GameData data) {
        OnlineMatch current = OnlineMatch.current();
        IrcGames.Match match = games.match();
        if (current == null || match == null || !current.id().equals(data.id())) return;
        long now = System.currentTimeMillis();
        if (OnlineMatch.isDesyncNotice(data.data())) {
            // the opponent found the boards no longer matching: no winner, and the hub's end left that follows finds
            // the match over already. Checked before receive, so no game reads it as data of its own.
            if (current.ending() != OnlineMatch.Ending.NONE) return;
            current.end(OnlineMatch.Ending.DESYNC, now);
            finishMatch(false);
            notifyOffScreen(resultLine(current));
            return;
        }
        OnlineMatch.Reply reply = current.receive(data.data(), now);
        if (reply.answer() != null) sendGame(reply.answer());
        if (reply.kind() == OnlineMatch.Kind.ENDED) {
            // a desync or the opponent's flag, lost well or final score: the leave tells the hub, and the opponent
            finishMatch();
            notifyOffScreen(resultLine(current));
        } else if (reply.kind() == OnlineMatch.Kind.MOVED && current instanceof ChessOnline chess && chess.myTurn()) {
            List<String> moves = chess.chess().notation();
            if (!moves.isEmpty()) notifyOffScreen(chess.opponent() + " played " + moves.get(moves.size() - 1) + ", your move");
        }
    }

    private void ended(IrcProtocol.End end) {
        IrcGames.Closed closed = games.ended(end);
        OnlineMatch current = OnlineMatch.current();
        long now = System.currentTimeMillis();
        // a table held back for this side's roll may end the match by the game: it counts over the hub's reason
        if (current != null && current.id().equals(end.id()) && current.ending() == OnlineMatch.Ending.NONE) {
            current.settleBeforeHubEnd(now);
            if (current.ending() != OnlineMatch.Ending.NONE) {
                // over by the game: the hub's end changes nothing, and it closed the match already (no leave)
                notifyOffScreen(resultLine(current));
                return;
            }
        }
        boolean live =current != null && current.id().equals(end.id()) && current.ending() == OnlineMatch.Ending.NONE;
        // the registered match, or the live game of one the hub ended while this client was away (none registered)
        if (closed == IrcGames.Closed.MATCH || (live && games.match() == null)) {
            // the hub ended it already: no leave
            if (!live) return;
            current.end(OnlineMatch.fromHub(end.reason()), now);
            notifyOffScreen(resultLine(current));
            return;
        }
        // SENT also covers ids this client never saw: only the two answers to our own challenge are told
        if (closed == IrcGames.Closed.SENT) {
            if (end.reason().equals("declined")) ChatUtil.sendInfo("Challenge declined");
            else if (end.reason().equals("expired")) ChatUtil.sendInfo("Challenge expired");
        }
    }

    /**
     * The match's own time: the chess clock, the pong ball, the prism piece, the pool shot rolling. Every client tick
     * and every frame of the match's screen; time is held while this client is down or the opponent away. True when
     * the match ended here.
     */
    public boolean pumpMatch() {
        OnlineMatch current = OnlineMatch.current();
        IrcGames.Match match = games.match();
        if (current == null || match == null || !match.id().equals(current.id()) || current.ending() != OnlineMatch.Ending.NONE) {
            return false;
        }
        long now = System.currentTimeMillis();
        boolean held = !IrcClient.INSTANCE.connected() || games.awaySecondsLeft(now) >= 0;
        OnlineMatch.Reply reply = current.tick(now, held);
        if (reply.answer() != null) sendGame(reply.answer());
        if (reply.kind() != OnlineMatch.Kind.ENDED) return false;
        finishMatch();
        notifyOffScreen(resultLine(current));
        return true;
    }

    /** The match's time, and the hub giving up on this client after 30 s offline. */
    private void tickMatch() {
        long now = System.currentTimeMillis();
        games.connection(IrcClient.INSTANCE.connected(), now);
        if (pumpMatch()) return;
        OnlineMatch current = OnlineMatch.current();
        if (current == null || current.ending() != OnlineMatch.Ending.NONE || games.match() == null) return;
        if (games.ownTimedOut(now)) {
            // the hub ended it already: no leave
            current.end(OnlineMatch.Ending.CONNECTION_LOST, now);
            games.clear();
            notifyOffScreen(resultLine(current));
        }
    }

    private static String resultLine(OnlineMatch match) {
        return IrcGames.title(match.game()) + " vs " + match.opponent() + ": " + match.resultTitle() + " (" + match.reason() + ")";
    }

    /** A line in chat, only when the match is not on screen. */
    private static void notifyOffScreen(String text) {
        GUIScreen gui = GUIScreen.getInstance();
        if (MC.gui.screen() == gui && gui.onGamesPage()) return;
        ChatUtil.sendInfo(text);
    }

    private void show(IrcProtocol.ChatLine line, boolean live) {
        lastShownTime = IrcHistory.newest(lastShownTime, line);
        if (isIgnored(line.conta())) return;
        if (MC.player == null) {
            if (pendingLines.size() == MAX_PENDING) pendingLines.poll();
            pendingLines.add(line);
            return;
        }
        print(line, live);
    }

    private void print(IrcProtocol.ChatLine line, boolean live) {
        String me = IrcClient.INSTANCE.conta();
        boolean mention = live && mentions.get() && !line.conta().equals(me) && ChatRoute.mentions(line.text(), me);
        MutableComponent name = Component.literal(line.conta())
                .withStyle(style -> style.withColor(ChatFormatting.WHITE)
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("Minecraft: " + line.nick()))));
        MutableComponent out = Component.literal("[IRC] ").withColor(TAG_COLOR).append(name)
                .append(Component.literal(": " + line.text()).withStyle(mention ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
        ChatUtil.sendSilentMessage(out);
        if (mention) MC.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f));
    }
}
