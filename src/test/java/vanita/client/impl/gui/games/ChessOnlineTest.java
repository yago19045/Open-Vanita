package vanita.client.impl.gui.games;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.ChessBoard.Move;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChessOnlineTest {
    private static Move m(String uci) {
        return new Move(ChessBoard.square(uci.substring(0, 2)), ChessBoard.square(uci.substring(2, 4)), 0);
    }

    @Test
    void theHostPlaysWhiteAndAMoveIsEncoded() {
        ChessOnline white = new ChessOnline("m", "bob", true, 0, 0);
        ChessOnline black = new ChessOnline("m", "alice", false, 0, 0);
        assertTrue(white.myTurn());
        assertFalse(black.myTurn());
        assertNull(black.move(m("e7e5"), 0));
        JsonObject data = white.move(m("e2e4"), 0);
        assertEquals(JsonParser.parseString("{\"move\":{\"from\":\"e2\",\"to\":\"e4\"},\"n\":0}"), data);
        assertEquals(ChessOnline.Kind.MOVED, black.receive(data, 0).kind());
        assertTrue(black.myTurn());
        assertEquals(1, black.chess().moveCount());
    }

    @Test
    void aRepeatIsIgnoredAndAGapAsksForTheMoves() {
        ChessOnline white = new ChessOnline("m", "bob", true, 0, 0);
        ChessOnline black = new ChessOnline("m", "alice", false, 0, 0);
        JsonObject first = white.move(m("e2e4"), 0);
        black.receive(first, 0);
        assertEquals(ChessOnline.Kind.IGNORED, black.receive(first, 0).kind());
        // a fresh white board gets move n 1 (it never saw n 0): a gap, it answers with its own (empty) list
        ChessOnline late = new ChessOnline("m", "bob", true, 0, 0);
        ChessOnline.Reply reply = late.receive(JsonParser.parseString("{\"move\":{\"from\":\"e7\",\"to\":\"e5\"},\"n\":1}").getAsJsonObject(), 0);
        assertEquals(ChessOnline.Kind.IGNORED, reply.kind());
        assertEquals(JsonParser.parseString("{\"sync\":[]}"), reply.answer());
    }

    @Test
    void syncCatchesUpTheShorterSide() {
        ChessOnline white = new ChessOnline("m", "bob", true, 0, 0);
        white.move(m("e2e4"), 0);
        ChessOnline fresh = new ChessOnline("m", "alice", false, 0, 0);
        // the fresh side has less: it answers nothing and catches up
        ChessOnline.Reply caught = fresh.receive(white.sync(0), 0);
        assertEquals(ChessOnline.Kind.MOVED, caught.kind());
        assertEquals(1, fresh.chess().moveCount());
        // a shorter sync gets the longer list back
        ChessOnline.Reply back = white.receive(new ChessOnline("m", "alice", false, 0, 0).sync(0), 0);
        assertEquals(JsonParser.parseString("{\"sync\":[\"e2e4\"]}"), back.answer());
        assertEquals(ChessOnline.Kind.IGNORED, white.receive(fresh.sync(0), 0).kind());
    }

    @Test
    void diverging_lists_end_the_match() {
        ChessOnline white = new ChessOnline("m", "bob", true, 0, 0);
        white.move(m("e2e4"), 0);
        assertEquals(ChessOnline.Kind.ENDED, white.receive(JsonParser.parseString("{\"sync\":[\"d2d4\"]}").getAsJsonObject(), 0).kind());
        assertEquals(ChessOnline.Ending.DESYNC, white.ending());
        assertNull(white.won());
    }

    @Test
    void promotionGoesAsALetter() {
        assertEquals(JsonParser.parseString("{\"from\":\"e7\",\"to\":\"e8\",\"promotion\":\"q\"}"),
                ChessOnline.encode(new Move(ChessBoard.square("e7"), ChessBoard.square("e8"), ChessBoard.QUEEN)));
        assertEquals(new Move(ChessBoard.square("a2"), ChessBoard.square("a1"), ChessBoard.KNIGHT),
                ChessOnline.decode(JsonParser.parseString("{\"from\":\"a2\",\"to\":\"a1\",\"promotion\":\"n\"}").getAsJsonObject()));
        assertNull(ChessOnline.decode(JsonParser.parseString("{\"from\":\"z9\",\"to\":\"a1\"}").getAsJsonObject()));
        assertNull(ChessOnline.parse("e2e9"));
    }

    @Test
    void theClockTravelsWithTheMoveAndFlagsWhenItRunsOut() {
        ChessOnline white = new ChessOnline("m", "bob", true, 5, 0);
        ChessOnline black = new ChessOnline("m", "alice", false, 5, 0);
        JsonObject data = white.move(m("e2e4"), 20_000);
        assertEquals(280_000, data.get("left").getAsLong());
        black.receive(data, 21_000);
        assertEquals(280_000, black.clock().left(ChessBoard.WHITE, 99_000));
        assertNull(black.flagIfOut(21_000 + 299_999));
        JsonObject flag = black.flagIfOut(21_000 + 300_000);
        assertEquals(JsonParser.parseString("{\"flag\":true}"), flag);
        assertEquals(ChessOnline.Ending.LOST_ON_TIME, black.ending());
        assertFalse(black.won());
        assertEquals(ChessOnline.Kind.ENDED, white.receive(flag, 400_000).kind());
        assertTrue(white.won());
    }

    @Test
    void onlyALostFlagIsToldAgainAfterADrop() {
        ChessOnline live = new ChessOnline("m", "bob", true, 5, 0);
        assertNull(live.endingNotice(0));
        ChessOnline flagged = new ChessOnline("m", "bob", true, 5, 0);
        flagged.flagIfOut(300_000);
        assertEquals(JsonParser.parseString("{\"flag\":true}"), flagged.endingNotice(0));
        ChessOnline resigned = new ChessOnline("m", "bob", true, 5, 0);
        resigned.end(ChessOnline.Ending.RESIGNED, 0);
        assertNull(resigned.endingNotice(0));
    }

    @Test
    void aFlagOnYourOwnTurnIsIgnored() {
        ChessOnline white = new ChessOnline("m", "bob", true, 5, 0);
        assertEquals(ChessOnline.Kind.IGNORED, white.receive(JsonParser.parseString("{\"flag\":true}").getAsJsonObject(), 0).kind());
        assertEquals(ChessOnline.Ending.NONE, white.ending());
    }

    @Test
    void mateEndsBothBoards() {
        ChessOnline white = new ChessOnline("m", "bob", true, 0, 0);
        ChessOnline black = new ChessOnline("m", "alice", false, 0, 0);
        String[] fools = {"f2f3", "e7e5", "g2g4", "d8h4"};
        for (int i = 0; i < fools.length; i++) {
            ChessOnline mover = i % 2 == 0 ? white : black;
            ChessOnline other = i % 2 == 0 ? black : white;
            other.receive(mover.move(m(fools[i]), 0), 0);
        }
        assertEquals(ChessOnline.Ending.GAME, white.ending());
        assertEquals(ChessOnline.Ending.GAME, black.ending());
        assertTrue(black.won());
        assertFalse(white.won());
        assertEquals("Checkmate", white.reason());
    }

    @Test
    void aMateDuringADropIsToldAgainAsTheMoveList() {
        ChessOnline white = new ChessOnline("m", "bob", true, 0, 0);
        ChessOnline black = new ChessOnline("m", "alice", false, 0, 0);
        black.receive(white.move(m("f2f3"), 0), 0);
        white.receive(black.move(m("e7e5"), 0), 0);
        black.receive(white.move(m("g2g4"), 0), 0);
        // black mates, but the move never reaches white
        black.move(m("d8h4"), 0);
        assertEquals(ChessOnline.Ending.GAME, black.ending());
        JsonObject notice = black.endingNotice(0);
        assertEquals(JsonParser.parseString("{\"sync\":[\"f2f3\",\"e7e5\",\"g2g4\",\"d8h4\"]}"), notice);
        assertEquals(ChessOnline.Kind.ENDED, white.receive(notice, 0).kind());
        assertEquals(ChessOnline.Ending.GAME, white.ending());
        assertFalse(white.won());
    }

    @Test
    void theCurrentMatchIsHeldUntilCleared() {
        ChessOnline match = new ChessOnline("m", "bob", true, 0, 0);
        ChessOnline.begin(match);
        assertNotNull(ChessOnline.current());
        ChessOnline.clear();
        assertNull(ChessOnline.current());
    }

    @Test
    void hubEndsMapToEndings() {
        assertEquals(ChessOnline.Ending.OPPONENT_LEFT, ChessOnline.fromHub("left"));
        assertEquals(ChessOnline.Ending.WALKOVER, ChessOnline.fromHub("timeout"));
        assertEquals(ChessOnline.Ending.CONNECTION_LOST, ChessOnline.fromHub("lost_timeout"));
        assertEquals(ChessOnline.Ending.GONE, ChessOnline.fromHub("gone"));
    }

    @Test
    void aGoneMatchIsNeitherWonNorLost() {
        ChessOnline gone = new ChessOnline("m", "bob", true, 5, 0);
        gone.end(ChessOnline.Ending.GONE, 0);
        assertNull(gone.won());
        assertEquals("The match ended while you were away", gone.reason());
    }
}
