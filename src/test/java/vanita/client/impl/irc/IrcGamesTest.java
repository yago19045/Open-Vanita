package vanita.client.impl.irc;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IrcGamesTest {
    private static final IrcProtocol.Start START = new IrcProtocol.Start("m1", "chess", "bob", true, 5, false);

    @Test
    void anInviteCanBeTakenOnceWithin60Seconds() {
        IrcGames games = new IrcGames();
        games.invited(new IrcProtocol.Invite("i1", "alice", "chess", 0), 1000);
        games.invited(new IrcProtocol.Invite("i2", "carol", "chess", 0), 1000);
        assertEquals("alice", games.take("i1", 1000 + IrcGames.INVITE_MS - 1).from());
        assertNull(games.take("i1", 1001));
        assertNull(games.take("i2", 1000 + IrcGames.INVITE_MS));
        assertNull(games.take("nope", 0));
    }

    @Test
    void aStartedMatchClearsTheInvites() {
        IrcGames games = new IrcGames();
        games.invited(new IrcProtocol.Invite("i1", "alice", "chess", 0), 0);
        games.started(START);
        assertEquals(new IrcGames.Match("m1", "chess", "bob", true, 5), games.match());
        assertNull(games.take("i1", 0));
    }

    @Test
    void endTellsWhatClosed() {
        IrcGames games = new IrcGames();
        games.invited(new IrcProtocol.Invite("i1", "alice", "chess", 0), 0);
        assertEquals(IrcGames.Closed.RECEIVED, games.ended(new IrcProtocol.End("i1", "expired")));
        assertEquals(IrcGames.Closed.SENT, games.ended(new IrcProtocol.End("i9", "declined")));
        games.started(START);
        assertEquals(IrcGames.Closed.SENT, games.ended(new IrcProtocol.End("other", "left")));
        assertNotNull(games.match());
        assertEquals(IrcGames.Closed.MATCH, games.ended(new IrcProtocol.End("m1", "left")));
        assertNull(games.match());
    }

    @Test
    void theAbsentOpponentCountsDownFrom30() {
        IrcGames games = new IrcGames();
        games.started(START);
        assertEquals(-1, games.awaySecondsLeft(0));
        games.waiting(new IrcProtocol.Wait("other", true), 0);
        assertEquals(-1, games.awaySecondsLeft(0));
        games.waiting(new IrcProtocol.Wait("m1", true), 1000);
        assertEquals(30, games.awaySecondsLeft(1000));
        assertEquals(20, games.awaySecondsLeft(10_500));
        assertEquals(0, games.awaySecondsLeft(40_000));
        games.waiting(new IrcProtocol.Wait("m1", false), 2000);
        assertEquals(-1, games.awaySecondsLeft(2000));
    }

    @Test
    void ownConnectionDown30SecondsLosesTheMatch() {
        IrcGames games = new IrcGames();
        games.connection(false, 0);
        assertFalse(games.ownTimedOut(IrcGames.AWAY_MS));
        games.started(START);
        games.connection(false, 1000);
        games.connection(false, 5000);
        assertFalse(games.ownTimedOut(1000 + IrcGames.AWAY_MS - 1));
        assertTrue(games.ownTimedOut(1000 + IrcGames.AWAY_MS));
        games.connection(true, 2000);
        assertFalse(games.ownTimedOut(1_000_000));
    }

    @Test
    void gameNamesInBothDirections() {
        assertEquals("chess", IrcGames.code("Xadrez"));
        assertEquals("pool", IrcGames.code("sinuca"));
        assertEquals("pong", IrcGames.code("pong"));
        assertEquals("prism", IrcGames.code("prism"));
        assertNull(IrcGames.code("damas"));
        assertEquals("Chess", IrcGames.title("chess"));
        assertEquals("Prism Drop", IrcGames.title("prism"));
    }

    @Test
    void onlyChessTakesAClock() {
        assertNull(IrcGames.clockError("chess", 0));
        assertNull(IrcGames.clockError("chess", 5));
        assertNull(IrcGames.clockError("chess", 10));
        assertEquals("Clock: 5 or 10 minutes", IrcGames.clockError("chess", 3));
        assertNull(IrcGames.clockError("pong", 0));
        assertEquals("Only xadrez has a clock", IrcGames.clockError("pool", 5));
    }

    @Test
    void anUnsentLeaveIsTakenOnceForItsMatch() {
        IrcGames games = new IrcGames();
        assertNull(games.takeUnsentLeave("m1"));
        JsonObject flag = new JsonObject();
        flag.addProperty("flag", true);
        games.rememberUnsentLeave("m1", flag);
        games.clear();
        assertNull(games.takeUnsentLeave("m2"));
        IrcGames.UnsentLeave leave = games.takeUnsentLeave("m1");
        assertEquals("m1", leave.id());
        assertEquals(flag, leave.notice());
        assertNull(games.takeUnsentLeave("m1"));
    }

    @Test
    void anUnsentLeaveMayHaveNoNotice() {
        IrcGames games = new IrcGames();
        games.rememberUnsentLeave("m1", null);
        games.started(START);
        IrcGames.UnsentLeave leave = games.takeUnsentLeave("m1");
        assertNotNull(leave);
        assertNull(leave.notice());
    }
}
