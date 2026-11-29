package vanita.client.impl.irc;

import java.util.List;

/**
 * The hub sends its last 40 lines on every connect; after a reconnect only the ones newer than what this game session
 * already showed go to the chat.
 */
public final class IrcHistory {
    /** Nothing shown yet this session: the whole history goes in. */
    public static final long NONE_SHOWN = Long.MIN_VALUE;

    private IrcHistory() {}

    /** The lines of {@code history} sent after {@code lastShownTime}, in order. */
    public static List<IrcProtocol.ChatLine> unseen(List<IrcProtocol.ChatLine> history, long lastShownTime) {
        return history.stream().filter(line -> line.time() > lastShownTime).toList();
    }

    /** {@code lastShownTime} once {@code line} is shown. */
    public static long newest(long lastShownTime, IrcProtocol.ChatLine line) {
        return Math.max(lastShownTime, line.time());
    }
}
