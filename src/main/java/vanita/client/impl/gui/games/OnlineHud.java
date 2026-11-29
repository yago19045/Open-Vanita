package vanita.client.impl.gui.games;

import com.google.gson.JsonObject;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.irc.IrcClient;
import vanita.client.impl.modules.categories.client.IRC;

/** What the online game screens share: the bar over the field, the waiting line, the end banner and its sound. */
final class OnlineHud {
    static final float BAR_H = 14;
    private static final float RESIGN_W = 54;

    /** The match whose result already sounded. */
    private OnlineMatch sounded;

    /** The header line: the result once over, the absent opponent's countdown, else {@code playing}. */
    static String status(OnlineMatch match, String playing) {
        if (match.ending() != OnlineMatch.Ending.NONE) return match.reason();
        String waiting = OnlineMatch.waitingLine(IRC.INSTANCE == null ? -1 : IRC.INSTANCE.awaySecondsLeft());
        return waiting != null ? waiting : playing;
    }

    /** "vs X" at the left of {@code row}, and Resign at its right while the match goes. */
    static void bar(GameDraw d, Box row, OnlineMatch match) {
        d.write("vs " + match.opponent(), row.x(), row.y() + (BAR_H - d.fontH()) / 2 + 1, d.text());
        if (match.ending() != OnlineMatch.Ending.NONE) return;
        d.button(new Box(row.right() - RESIGN_W, row.y(), RESIGN_W, BAR_H), "Resign", false, () -> {
            if (IRC.INSTANCE != null) IRC.INSTANCE.leaveMatch();
        });
    }

    /** The result over {@code over} once the match ended; a click or Space gives way to the local game. */
    static void banner(GameDraw d, Box over, OnlineMatch match) {
        if (match.ending() == OnlineMatch.Ending.NONE) return;
        d.banner(over, match.resultTitle(), match.reason() + " - click or Space");
    }

    /** The result's sound, once per match. */
    void sound(OnlineMatch match) {
        if (match.ending() == OnlineMatch.Ending.NONE || sounded == match) return;
        sounded = match;
        Boolean won = match.won();
        if (won == null) GameSound.chime();
        else if (won) GameSound.win();
        else GameSound.lose();
    }

    /** The match's time, every frame of its screen (smoother than the client tick alone). */
    static void pump() {
        if (IRC.INSTANCE != null) IRC.INSTANCE.pumpMatch();
    }

    /** The match's time is held (this client offline or the opponent away), as {@code IRC.pumpMatch} holds it: no play goes out. */
    static boolean held() {
        return IRC.INSTANCE == null || !IrcClient.INSTANCE.connected() || IRC.INSTANCE.awaySecondsLeft() >= 0;
    }

    /** Leaving the screen: a match going on is left (the opponent wins); either way it is let go. */
    static void close(OnlineMatch match) {
        if (match == null) return;
        if (match.ending() == OnlineMatch.Ending.NONE && IRC.INSTANCE != null) IRC.INSTANCE.leaveMatch();
        OnlineMatch.clear();
    }

    static void send(JsonObject data) {
        if (data != null && IRC.INSTANCE != null) IRC.INSTANCE.sendGame(data);
    }
}
