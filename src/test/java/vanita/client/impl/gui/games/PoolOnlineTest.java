package vanita.client.impl.gui.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PoolOnlineTest {
    private static PoolOnline host() {
        return new PoolOnline("m", "bob", true, new Random(1));
    }

    private static PoolOnline guest() {
        return new PoolOnline("m", "alice", false, new Random(2));
    }

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    private static void sameTable(PoolOnline a, PoolOnline b) {
        for (int i = 0; i < 16; i++) {
            assertEquals(a.pool().ball(i).x, b.pool().ball(i).x, "x of " + i);
            assertEquals(a.pool().ball(i).y, b.pool().ball(i).y, "y of " + i);
            assertEquals(a.pool().ball(i).pocketed, b.pool().ball(i).pocketed, "down of " + i);
        }
        assertEquals(a.pool().turn(), b.pool().turn());
        assertEquals(a.pool().inHand(), b.pool().inHand());
    }

    @Test
    void theHostRacksAndTheGuestTakesTheTable() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        assertTrue(host.ready());
        assertFalse(guest.ready());
        assertNull(guest.opening());
        assertEquals(json("{\"ask\":true}"), guest.sync(0));
        assertEquals(host.opening(), host.receive(json("{\"ask\":true}"), 0).answer());
        assertEquals(OnlineMatch.Kind.MOVED, guest.receive(host.opening(), 0).kind());
        assertTrue(guest.ready());
        sameTable(host, guest);
        assertTrue(host.myTurn());
        assertFalse(guest.myTurn());
    }

    @Test
    void aShotRollsTheSameOnBothTables() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        guest.receive(host.opening(), 0);
        JsonObject shot = host.shoot(0, 1);
        assertNotNull(shot);
        assertEquals(0, shot.get("n").getAsInt());
        assertFalse(host.myTurn());
        assertEquals(OnlineMatch.Kind.MOVED, guest.receive(shot, 0).kind());
        assertFalse(guest.myTurn());
        JsonObject table = null;
        for (long t = 0; t <= 30_000 && (table == null || guest.awaiting()); t += 16) {
            OnlineMatch.Reply reply = host.tick(t, false);
            if (reply.answer() != null) {
                table = reply.answer();
                guest.receive(table, t);
            }
            guest.tick(t, false);
        }
        assertNotNull(table);
        assertEquals(1, table.get("n").getAsInt());
        assertFalse(guest.awaiting());
        assertEquals(1, guest.shots());
        sameTable(host, guest);
        assertTrue(host.takeImpact() > 0);
        assertEquals(0, host.takeImpact());
    }

    @Test
    void aShotOutOfTurnIsADesync() {
        PoolOnline host = host();
        assertEquals(OnlineMatch.Kind.ENDED, host.receive(json("{\"shot\":{\"angle\":0,\"power\":0.5},\"n\":0}"), 0).kind());
        assertEquals(OnlineMatch.Ending.DESYNC, host.ending());
        assertNull(host.won());
        assertNull(guest().shoot(0, 1));
    }

    @Test
    void aBrokenTableIsADesync() {
        PoolOnline guest = guest();
        JsonObject short15 = host().opening();
        short15.getAsJsonArray("balls").remove(15);
        guest.receive(short15, 0);
        assertEquals(OnlineMatch.Ending.DESYNC, guest.ending());
        PoolOnline other = guest();
        JsonObject sameGroups = host().opening();
        JsonArray groups = new JsonArray();
        groups.add(1);
        groups.add(1);
        sameGroups.add("groups", groups);
        other.receive(sameGroups, 0);
        assertEquals(OnlineMatch.Ending.DESYNC, other.ending());
    }

    @Test
    void aGapIsAnsweredWithTheTable() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        guest.receive(host.opening(), 0);
        OnlineMatch.Reply reply = guest.receive(json("{\"shot\":{\"angle\":0,\"power\":0.5},\"n\":3}"), 0);
        assertEquals(OnlineMatch.Kind.IGNORED, reply.kind());
        assertEquals(guest.sync(0), reply.answer());
        assertEquals(OnlineMatch.Ending.NONE, guest.ending());
    }

    @Test
    void ballInHandIsPlacedOnBothTables() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        guest.receive(host.opening(), 0);
        // the host misses everything: the guest has ball in hand
        host.pool().resolve(-1, false);
        guest.receive(host.sync(0), 0);
        assertTrue(guest.myTurn());
        assertTrue(guest.pool().inHand());
        JsonObject place = guest.place(150.004f, 20);
        assertEquals(json("{\"place\":{\"x\":150,\"y\":20},\"n\":0}"), place);
        assertEquals(OnlineMatch.Kind.MOVED, host.receive(place, 0).kind());
        assertEquals(150, host.pool().ball(0).x);
        PoolLogic.Ball one = host.pool().ball(1);
        host.receive(json("{\"place\":{\"x\":" + one.x + ",\"y\":" + one.y + "},\"n\":0}"), 0);
        assertEquals(OnlineMatch.Ending.DESYNC, host.ending());
    }

    @Test
    void theEightDownEndsTheMatch() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        guest.receive(host.opening(), 0);
        // the 8 hit first and sunk on the break: the host loses
        host.pool().resolve(8, false, 8);
        OnlineMatch.Reply reply = guest.receive(PoolOnline.write(host.pool(), 1), 0);
        assertEquals(OnlineMatch.Kind.ENDED, reply.kind());
        assertTrue(guest.won());
        assertEquals("The 8-ball is down", guest.reason());
        assertEquals(PoolOnline.write(guest.pool(), 1), guest.endingNotice(0));
    }

    @Test
    void aTableLostInADropIsAskedForAgain() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        guest.receive(host.opening(), 0);
        guest.receive(host.shoot(0, 1), 0);
        // both roll to the end; the host's table is lost while the guest is away
        boolean sent = false;
        for (long t = 0; t <= 30_000 && !sent; t += 16) {
            sent = host.tick(t, false).answer() != null;
            guest.tick(t, false);
        }
        assertTrue(sent);
        assertTrue(guest.awaiting());
        JsonObject ask = guest.sync(0);
        assertEquals(json("{\"ask\":true}"), ask);
        JsonObject answer = host.receive(ask, 0).answer();
        assertNotNull(answer);
        guest.receive(answer, 0);
        assertEquals(1, guest.shots());
        assertFalse(guest.awaiting());
        sameTable(host, guest);
    }

    @Test
    void anAskWhileTheShotStillRollsIsAnsweredWhenItStops() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        guest.receive(host.opening(), 0);
        guest.receive(host.shoot(0, 1), 0);
        host.tick(0, false);
        host.tick(16, false);
        JsonObject ask = guest.sync(16);
        assertEquals(json("{\"ask\":true}"), ask);
        // the host still rolls: the empty ping, never a request back
        assertEquals(new JsonObject(), host.receive(ask, 16).answer());
        JsonObject table = null;
        for (long t = 32; t <= 30_000 && table == null; t += 16) table = host.tick(t, false).answer();
        assertNotNull(table);
        guest.receive(table, 30_000);
        for (long t = 30_000; t <= 34_000 && guest.awaiting(); t += 16) guest.tick(t, false);
        assertEquals(1, guest.shots());
        assertFalse(guest.awaiting());
    }

    /** What IRC.ended does with a hub end of the live match: settle first, then the hub's reason only if still live. */
    private static void hubEnd(OnlineMatch match, String reason, long now) {
        match.settleBeforeHubEnd(now);
        if (match.ending() == OnlineMatch.Ending.NONE) match.end(OnlineMatch.fromHub(reason), now);
    }

    @Test
    void aFinalTableMidRollEndsTheMatchBeforeTheHubsLeft() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        guest.receive(host.opening(), 0);
        guest.receive(host.shoot(0, 1), 0);
        // the guest's roll of the shot is still going
        for (long t = 0; t <= 48; t += 16) guest.tick(t, false);
        assertTrue(guest.pool().moving());
        // the shooter's final table: the 8 down on the break, the host loses
        PoolOnline shooter = host();
        shooter.pool().resolve(8, false, 8);
        OnlineMatch.Reply reply = guest.receive(PoolOnline.write(shooter.pool(), 1), 64);
        assertEquals(OnlineMatch.Kind.ENDED, reply.kind());
        assertFalse(guest.pool().moving());
        // the shooter's leave comes back as the hub's end left
        hubEnd(guest, "left", 70);
        assertEquals(OnlineMatch.Ending.GAME, guest.ending());
        assertTrue(guest.won());
        assertEquals("The 8-ball is down", guest.reason());
        assertEquals(PoolOnline.write(shooter.pool(), 1), guest.endingNotice(70));
    }

    @Test
    void aTableHeldForTheRollIsPutDownBeforeTheHubEnd() {
        PoolOnline host = host();
        PoolOnline guest = guest();
        guest.receive(host.opening(), 0);
        guest.receive(host.shoot(0, 1), 0);
        for (long t = 0; t <= 48; t += 16) guest.tick(t, false);
        assertTrue(guest.pool().moving());
        PoolOnline other = host();
        other.pool().resolve(-1, false);
        assertEquals(OnlineMatch.Kind.IGNORED, guest.receive(PoolOnline.write(other.pool(), 1), 64).kind());
        assertTrue(guest.awaiting());
        hubEnd(guest, "left", 70);
        // the held table went down first, and the balls stopped with it
        assertEquals(1, guest.shots());
        assertFalse(guest.awaiting());
        assertFalse(guest.pool().moving());
        assertEquals(OnlineMatch.Ending.OPPONENT_LEFT, guest.ending());
        assertTrue(guest.won());
    }
}
