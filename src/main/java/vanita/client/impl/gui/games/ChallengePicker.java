package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.irc.IrcClient;
import vanita.client.impl.irc.IrcGames;
import vanita.client.impl.irc.IrcProtocol;
import vanita.client.impl.modules.categories.client.IRC;

import java.util.Comparator;
import java.util.List;

/** Who to challenge to the screen's game: the IRC's online players, and for chess the clock to play on. */
final class ChallengePicker {
    private static final int[] CLOCKS = {0, 5, 10};
    private static final String[] CLOCK_NAMES = {"No clock", "5 min", "10 min"};
    private static final float ROW_H = 14;

    /** The hub's code of the game: chess, pool, pong or prism. */
    private final String game;
    private boolean open;
    private int clock;

    ChallengePicker(String game) {
        this.game = game;
    }

    boolean open() {
        return open;
    }

    void show() {
        open = true;
    }

    void hide() {
        open = false;
    }

    /** Drawn over {@code over} (the board); its buttons take the clicks there. */
    void render(GameDraw d, Box over) {
        d.rect(over.x(), over.y(), over.right(), over.bottom(), d.argb(0x000000, 170));
        Box panel = new Box(over.x() + over.w() * 0.15f, over.y() + over.h() * 0.1f, over.w() * 0.7f, over.h() * 0.8f);
        d.card(panel);
        float x = panel.x() + 6;
        float y = panel.y() + 6;
        d.write("Challenge to " + IrcGames.title(game), x, y, d.argb(d.accent(), 255));
        y += d.fontH() + 6;
        boolean chess = game.equals("chess");
        if (chess) {
            float pillW = (panel.w() - 12 - 4 * (CLOCKS.length - 1)) / CLOCKS.length;
            for (int i = 0; i < CLOCKS.length; i++) {
                int pick = i;
                d.button(new Box(x + i * (pillW + 4), y, pillW, ROW_H), CLOCK_NAMES[i], clock == i, () -> {
                    clock = pick;
                    GameSound.tick();
                });
            }
            y += ROW_H + 6;
        }
        boolean connected = IrcClient.INSTANCE.connected();
        String me = IrcClient.INSTANCE.conta();
        List<IrcProtocol.IrcUser> users = connected
                ? IrcClient.INSTANCE.state().users().stream()
                        .filter(u -> !u.conta().equalsIgnoreCase(me))
                        .sorted(Comparator.comparing(IrcProtocol.IrcUser::conta, String.CASE_INSENSITIVE_ORDER))
                        .toList()
                : List.of();
        float bottom = panel.bottom() - 6 - ROW_H - 4;
        if (users.isEmpty()) d.write(connected ? "Nobody online" : "IRC disconnected", x, y, d.muted());
        for (IrcProtocol.IrcUser user : users) {
            if (y + ROW_H > bottom) break;
            d.button(new Box(x, y, panel.w() - 12, ROW_H), user.conta() + "  (" + user.nick() + ")", false, () -> {
                if (IRC.INSTANCE != null && IRC.INSTANCE.challenge(user.conta(), game, chess ? CLOCKS[clock] : 0)) {
                    hide();
                    GameSound.click();
                }
            });
            y += ROW_H + 2;
        }
        d.button(new Box(panel.right() - 6 - 50, panel.bottom() - 6 - ROW_H, 50, ROW_H), "Cancel", false, () -> {
            hide();
            GameSound.click();
        });
    }
}
