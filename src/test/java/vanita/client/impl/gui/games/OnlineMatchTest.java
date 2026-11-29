package vanita.client.impl.gui.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OnlineMatchTest {
    /** The least a game needs: its result is whatever the test sets. */
    private static final class Stub extends OnlineMatch {
        int stops;
        Boolean result = true;

        Stub() {
            super("m", "bob", true);
        }

        @Override
        public String game() {
            return "stub";
        }

        @Override
        public Reply receive(JsonObject data, long now) {
            return IGNORED;
        }

        @Override
        protected void stopped(long now) {
            stops++;
        }

        @Override
        protected Boolean gameWon() {
            return result;
        }

        @Override
        protected String gameReason() {
            return "Stub over";
        }
    }

    @Test
    void aMatchEndsOnceAndStopsItsGame() {
        Stub stub = new Stub();
        stub.end(OnlineMatch.Ending.GAME, 0);
        stub.end(OnlineMatch.Ending.RESIGNED, 0);
        assertEquals(OnlineMatch.Ending.GAME, stub.ending());
        assertEquals(1, stub.stops);
        assertTrue(stub.won());
        assertEquals("Stub over", stub.reason());
        assertEquals("You win!", stub.resultTitle());
    }

    @Test
    void endingsMapToAResult() {
        Stub left = new Stub();
        left.end(OnlineMatch.Ending.OPPONENT_LEFT, 0);
        assertTrue(left.won());
        assertEquals("Your opponent left", left.reason());
        Stub resigned = new Stub();
        resigned.end(OnlineMatch.Ending.RESIGNED, 0);
        assertFalse(resigned.won());
        assertEquals("You lose", resigned.resultTitle());
        Stub desync = new Stub();
        desync.end(OnlineMatch.Ending.DESYNC, 0);
        assertNull(desync.won());
        assertEquals("Match over", desync.resultTitle());
        Stub draw = new Stub();
        draw.result = null;
        draw.end(OnlineMatch.Ending.GAME, 0);
        assertNull(draw.won());
        assertEquals("Draw", draw.resultTitle());
        Stub live = new Stub();
        assertNull(live.won());
        assertEquals("", live.resultTitle());
        assertTrue(live.sync(0).entrySet().isEmpty());
        assertEquals(OnlineMatch.Kind.IGNORED, live.tick(0, false).kind());
        assertNull(live.opening());
        assertNull(live.endingNotice(0));
    }

    @Test
    void floatsTravelAtTwoDecimals() {
        assertEquals(1.23f, OnlineMatch.wire(1.2345f));
        assertEquals(-110.25f, OnlineMatch.wire(-110.25f));
        assertEquals(0f, OnlineMatch.wire(0.004f));
    }

    @Test
    void numbersFromTheWireAreChecked() {
        assertEquals(5f, OnlineMatch.number(new JsonPrimitive(5), 0, 10));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.number(new JsonPrimitive(11), 0, 10));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.checked(Float.NaN, 0, 10));
        assertEquals(3, OnlineMatch.whole(new JsonPrimitive(3), 0, 5));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.whole(new JsonPrimitive(2.5), 0, 5));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.whole(new JsonPrimitive(6), 0, 5));
    }

    @Test
    void onlyRealNumbersAndBooleansAreRead() {
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.number(new JsonPrimitive("5"), 0, 10));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.whole(new JsonPrimitive("3"), 0, 5));
        JsonArray one = new JsonArray();
        one.add(3);
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.number(one, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.whole(one, 0, 5));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.number(new JsonPrimitive(true), 0, 10));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.number(JsonNull.INSTANCE, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.whole(new JsonObject(), 0, 5));
        assertTrue(OnlineMatch.flag(new JsonPrimitive(true)));
        assertFalse(OnlineMatch.flag(new JsonPrimitive(false)));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.flag(new JsonPrimitive("true")));
        assertThrows(IllegalArgumentException.class, () -> OnlineMatch.flag(new JsonPrimitive(1)));
    }

    @Test
    void theWaitingLine() {
        assertNull(OnlineMatch.waitingLine(-1));
        assertEquals("Waiting for opponent 12s", OnlineMatch.waitingLine(12));
    }

    @Test
    void createMakesTheGamesItKnows() {
        assertTrue(OnlineMatch.create("chess", "m", "bob", true, 5, 0) instanceof ChessOnline);
        assertTrue(OnlineMatch.create("pong", "m", "bob", true, 0, 0) instanceof PongOnline);
        assertTrue(OnlineMatch.create("pool", "m", "bob", false, 0, 0) instanceof PoolOnline);
        OnlineMatch prism = OnlineMatch.create("prism", "m", "bob", true, 0, 0);
        assertTrue(prism instanceof PrismOnline);
        assertTrue(prism.opening().has("seed"));
        assertNull(OnlineMatch.create("checkers", "m", "bob", true, 0, 0));
    }

    @Test
    void theCurrentMatchIsAnyGameAndChessOnlyFindsChess() {
        Stub stub = new Stub();
        OnlineMatch.begin(stub);
        assertSame(stub, OnlineMatch.current());
        assertNull(ChessOnline.current());
        OnlineMatch.clear();
        assertNull(OnlineMatch.current());
    }

    @Test
    void aDesyncIsToldTheSameWayInEveryGame() {
        JsonObject notice = OnlineMatch.desyncNotice();
        assertEquals(JsonParser.parseString("{\"desync\":true}"), notice);
        assertTrue(OnlineMatch.isDesyncNotice(notice));
        OnlineMatch[] matches = {new Stub(), new ChessOnline("m", "bob", true, 0, 0), new PongOnline("m", "bob", true),
                new PoolOnline("m", "bob", true), new PrismOnline("m", "bob", true, 42)};
        for (OnlineMatch match : matches) {
            match.end(OnlineMatch.Ending.DESYNC, 0);
            assertEquals(notice, match.endingNotice(0), match.game());
            assertNull(match.won(), match.game());
        }
    }

    @Test
    void onlyTheBooleanTrueIsADesyncNotice() {
        for (String data : new String[]{"{}", "{\"desync\":false}", "{\"desync\":\"true\"}", "{\"desync\":1}",
                "{\"desync\":[true]}", "{\"desync\":null}", "{\"well\":[]}"}) {
            assertFalse(OnlineMatch.isDesyncNotice(JsonParser.parseString(data).getAsJsonObject()), data);
        }
        assertFalse(OnlineMatch.isDesyncNotice(null));
        assertTrue(OnlineMatch.isDesyncNotice(JsonParser.parseString("{\"desync\":true,\"n\":3}").getAsJsonObject()));
    }

    @Test
    void theHubEndIsSettledFirstAndChangesNothingOnceOver() {
        Stub stub = new Stub();
        // the base hook does nothing
        stub.settleBeforeHubEnd(0);
        assertEquals(OnlineMatch.Ending.NONE, stub.ending());
        stub.end(OnlineMatch.Ending.GAME, 0);
        stub.end(OnlineMatch.fromHub("left"), 0);
        assertEquals(OnlineMatch.Ending.GAME, stub.ending());
    }
}
