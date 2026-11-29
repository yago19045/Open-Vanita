package vanita.client.impl.gui.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrismOnlineTest {
    private static PrismOnline host() {
        return new PrismOnline("m", "bob", true, 42);
    }

    private static PrismOnline guest() {
        return new PrismOnline("m", "alice", false, 7);
    }

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    @Test
    void theHostSendsTheSeedAndTheGuestDealsTheSamePieces() {
        PrismOnline host = host();
        PrismOnline guest = guest();
        assertNull(guest.prism());
        assertNull(guest.opening());
        assertEquals(json("{\"ask\":true}"), guest.sync(0));
        assertEquals(json("{\"seed\":42}"), host.opening());
        assertEquals(json("{\"seed\":42}"), host.receive(json("{\"ask\":true}"), 0).answer());
        guest.receive(host.opening(), 0);
        assertNotNull(guest.prism());
        assertEquals(host.prism().piece(), guest.prism().piece());
        assertEquals(host.prism().next(), guest.prism().next());
    }

    @Test
    void aLandingSendsTheWellAndTheGarbage() {
        PrismOnline host = host();
        PrismOnline guest = guest();
        guest.receive(host.opening(), 0);
        // a full row of two colours taking turns: it clears and owes one row of garbage
        for (int x = 0; x < PrismLogic.W; x++) host.prism().set(x, PrismLogic.H - 1, 1 + x % 2);
        host.prism().resolve();
        host.drop();
        OnlineMatch.Reply reply = host.tick(0, false);
        assertEquals(OnlineMatch.Kind.MOVED, reply.kind());
        JsonObject data = reply.answer();
        assertEquals(PrismLogic.H, data.getAsJsonArray("well").size());
        assertEquals(1, data.get("garbage").getAsInt());
        assertFalse(data.has("lost"));
        assertEquals(OnlineMatch.Kind.IGNORED, host.tick(10, false).kind());
        guest.receive(data, 0);
        assertArrayEquals(host.prism().rowMasks(), guest.theirWell());
        assertEquals(1, guest.prism().garbageIn());
    }

    @Test
    void toppingOutLosesAndTellsTheOpponent() {
        PrismOnline host = host();
        PrismOnline guest = guest();
        guest.receive(host.opening(), 0);
        // every row but the top nearly full: no row complete, and grey makes no colour group
        for (int y = 1; y < PrismLogic.H; y++) {
            for (int x = 0; x < PrismLogic.W - 1; x++) host.prism().set(x, y, PrismLogic.GARBAGE);
        }
        host.drop();
        OnlineMatch.Reply reply = host.tick(0, false);
        assertEquals(OnlineMatch.Kind.ENDED, reply.kind());
        assertTrue(reply.answer().get("lost").getAsBoolean());
        assertFalse(host.won());
        assertEquals("Your well filled up", host.reason());
        assertTrue(host.endingNotice(0).get("lost").getAsBoolean());
        assertEquals(OnlineMatch.Kind.ENDED, guest.receive(reply.answer(), 0).kind());
        assertTrue(guest.won());
        assertEquals("Their well filled up", guest.reason());
        assertNull(guest.endingNotice(0));
    }

    @Test
    void dataThatDoesNotFitIsADesync() {
        PrismOnline guest = guest();
        guest.receive(json("{\"well\":[1,2]}"), 0);
        assertEquals(OnlineMatch.Ending.DESYNC, guest.ending());
        PrismOnline other = guest();
        other.receive(json("{\"garbage\":0}"), 0);
        assertEquals(OnlineMatch.Ending.DESYNC, other.ending());
        PrismOnline quiet = guest();
        assertEquals(OnlineMatch.Kind.IGNORED, quiet.receive(new JsonObject(), 0).kind());
        assertEquals(OnlineMatch.Ending.NONE, quiet.ending());
    }

    @Test
    void heldTimeStopsThePiece() {
        PrismOnline host = host();
        host.tick(0, false);
        int y = host.prism().piece().get(1).y();
        // twenty held ticks of 100 ms: two seconds, enough rows to fall if time ran
        for (int i = 1; i <= 20; i++) host.tick(i * 100L, true);
        host.tick(2_050, false);
        assertEquals(y, host.prism().piece().get(1).y());
    }

    @Test
    void aSeedLostInADropIsAskedForAgain() {
        PrismOnline host = host();
        PrismOnline guest = guest();
        // the opening went out while the guest was away: the hub kept nothing, only the guest's sync comes back
        JsonObject ask = guest.sync(0);
        assertTrue(ask.get("ask").getAsBoolean());
        JsonObject answer = host.receive(ask, 0).answer();
        // the answer is the seed, never another ask, so two waiting sides cannot loop
        assertFalse(answer.has("ask"));
        // a guest asked by mistake answers nothing, so it cannot ask back either
        assertNull(guest.receive(json("{\"ask\":true}"), 0).answer());
        assertEquals(OnlineMatch.Ending.NONE, guest.ending());
        guest.receive(answer, 0);
        assertNotNull(guest.prism());
        assertEquals(host.prism().piece(), guest.prism().piece());
        // with the seed, its sync is the well, no longer a request
        assertFalse(guest.sync(0).has("ask"));
        assertTrue(guest.sync(0).has("well"));
    }

    @Test
    void theHostComingBackCarriesTheSeedInItsSync() {
        PrismOnline host = host();
        PrismOnline guest = guest();
        // the opening was lost and the host is the side that comes back: its sync alone is enough
        JsonObject sync = host.sync(0);
        assertEquals(42, sync.get("seed").getAsInt());
        assertTrue(sync.has("well"));
        assertNull(guest.receive(sync, 0).answer());
        assertNotNull(guest.prism());
        assertEquals(host.prism().next(), guest.prism().next());
    }

    @Test
    void garbageBeforeTheSeedWaitsForTheWell() {
        PrismOnline host = host();
        PrismOnline guest = guest();
        guest.receive(json("{\"garbage\":2}"), 0);
        guest.receive(host.opening(), 0);
        assertEquals(2, guest.prism().garbageIn());
    }

    @Test
    void theSeedIsTheHostsAndNeverChanges() {
        PrismOnline host = host();
        host.receive(json("{\"seed\":42}"), 0);
        assertEquals(OnlineMatch.Ending.DESYNC, host.ending());
        PrismOnline guest = guest();
        guest.receive(json("{\"seed\":42}"), 0);
        guest.receive(json("{\"seed\":42}"), 0);
        assertEquals(OnlineMatch.Ending.NONE, guest.ending());
        guest.receive(json("{\"seed\":43}"), 0);
        assertEquals(OnlineMatch.Ending.DESYNC, guest.ending());
    }

    @Test
    void onlyRealNumbersAndBooleansAreRead() {
        for (String bad : new String[]{"{\"seed\":\"42\"}", "{\"seed\":4.5}", "{\"lost\":\"true\"}", "{\"lost\":1}",
                "{\"ask\":1}", "{\"garbage\":[1]}", "{\"well\":[0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,256]}"}) {
            PrismOnline guest = guest();
            guest.receive(json(bad), 0);
            assertEquals(OnlineMatch.Ending.DESYNC, guest.ending(), bad);
        }
    }

    @Test
    void noDropWhileTimeIsHeld() {
        PrismOnline host = host();
        host.tick(0, true);
        host.drop();
        assertEquals(0, host.prism().pieces());
        host.tick(10, false);
        host.drop();
        assertEquals(1, host.prism().pieces());
    }

    /** A full bottom row of two colours taking turns: it clears on the next landing and owes garbage. */
    private static void fullRow(PrismLogic prism) {
        for (int x = 0; x < PrismLogic.W; x++) prism.set(x, PrismLogic.H - 1, 1 + x % 2);
        prism.resolve();
    }

    @Test
    void heldDropsGoOutAtMostEveryFiftyMsWithTheGarbageSummed() {
        PrismOnline host = host();
        // the same well played alone, to count the garbage the landings owe
        PrismLogic twin = new PrismLogic(42);
        host.tick(0, false);
        fullRow(host.prism());
        host.drop();
        fullRow(twin);
        twin.drop();
        OnlineMatch.Reply first = host.tick(1, false);
        assertEquals(twin.takeGarbage(), first.answer().get("garbage").getAsInt());
        // key repeat: two more landings, each clearing a row, inside the 50 ms
        int sent = 0;
        int owed = 0;
        for (long t = 2; t < 1 + PrismOnline.SEND_MS; t += 5) {
            if (t == 7 || t == 17) {
                fullRow(host.prism());
                host.drop();
                fullRow(twin);
                twin.drop();
                owed += twin.takeGarbage();
            }
            if (host.tick(t, false).answer() != null) sent++;
        }
        assertEquals(0, sent);
        assertTrue(owed >= 2);
        OnlineMatch.Reply merged = host.tick(1 + PrismOnline.SEND_MS, false);
        assertEquals(OnlineMatch.Kind.MOVED, merged.kind());
        // the latest well, and the garbage of both landings
        assertEquals(owed, merged.answer().get("garbage").getAsInt());
        assertArrayEquals(twin.rowMasks(), host.prism().rowMasks());
        JsonArray rows = new JsonArray();
        for (int mask : host.prism().rowMasks()) rows.add(mask);
        assertEquals(rows, merged.answer().getAsJsonArray("well"));
        // nothing new: nothing sent
        assertNull(host.tick(200, false).answer());
    }

    @Test
    void aLossGoesOutAtOnceDespiteTheCap() {
        PrismOnline host = host();
        host.tick(0, false);
        host.drop();
        assertNotNull(host.tick(1, false).answer());
        for (int y = 1; y < PrismLogic.H; y++) {
            for (int x = 0; x < PrismLogic.W - 1; x++) host.prism().set(x, y, PrismLogic.GARBAGE);
        }
        host.drop();
        OnlineMatch.Reply reply = host.tick(2, false);
        assertEquals(OnlineMatch.Kind.ENDED, reply.kind());
        assertTrue(reply.answer().get("lost").getAsBoolean());
    }
}
