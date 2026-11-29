package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IrcHistoryTest {
    private static IrcProtocol.ChatLine line(long time) {
        return new IrcProtocol.ChatLine("ana", "Ana", "oi " + time, time);
    }

    @Test
    void firstConnectShowsEverything() {
        List<IrcProtocol.ChatLine> history = List.of(line(1), line(2), line(3));
        assertEquals(history, IrcHistory.unseen(history, IrcHistory.NONE_SHOWN));
    }

    @Test
    void reconnectShowsOnlyLinesNewerThanTheLastShown() {
        List<IrcProtocol.ChatLine> history = List.of(line(1), line(2), line(3), line(4));
        assertEquals(List.of(line(3), line(4)), IrcHistory.unseen(history, 2));
        assertEquals(List.of(), IrcHistory.unseen(history, 4));
    }

    @Test
    void newestKeepsTheLatestTime() {
        assertEquals(5, IrcHistory.newest(5, line(3)));
        assertEquals(7, IrcHistory.newest(5, line(7)));
        assertEquals(7, IrcHistory.newest(IrcHistory.NONE_SHOWN, line(7)));
    }
}
