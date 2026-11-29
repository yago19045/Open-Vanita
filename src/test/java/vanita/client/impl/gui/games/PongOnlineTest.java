package vanita.client.impl.gui.games;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PongOnlineTest {
    private static PongOnline host() {
        return new PongOnline("m", "bob", true, new Random(1));
    }

    private static PongOnline guest() {
        return new PongOnline("m", "alice", false, new Random(2));
    }

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    @Test
    void theHostSendsItsStateAtMostEvery50ms() {
        PongOnline host = host();
        OnlineMatch.Reply first = host.tick(0, false);
        assertEquals(OnlineMatch.Kind.MOVED, first.kind());
        JsonObject state = first.answer();
        assertEquals(4, state.getAsJsonArray("b").size());
        assertEquals(2, state.getAsJsonArray("p").size());
        assertEquals(2, state.getAsJsonArray("s").size());
        assertTrue(state.get("w").getAsBoolean());
        assertNull(host.tick(20, false).answer());
        assertNotNull(host.tick(60, false).answer());
    }

    @Test
    void heldTimeStandsStill() {
        PongOnline host = host();
        host.tick(0, false);
        host.pong().place(100, 60, 100, 0);
        assertNull(host.tick(80, true).answer());
        assertEquals(100, host.pong().ballX());
        host.tick(100, false);
        assertEquals(102, host.pong().ballX(), 0.01);
    }

    @Test
    void theGuestSeesItselfOnTheLeft() {
        PongOnline guest = guest();
        assertEquals(OnlineMatch.Kind.MOVED, guest.receive(json("{\"b\":[150,60,100,0],\"p\":[30,90],\"s\":[1,0],\"w\":false}"), 0).kind());
        PongOnline.View view = guest.view();
        assertEquals(50, view.ballX());
        assertEquals(60, view.ballY());
        assertEquals(0, view.myScore());
        assertEquals(1, view.theirScore());
        assertFalse(view.serving());
        assertEquals(List.of(PongLogic.Event.AI_SCORES), guest.takeEvents());
        assertTrue(guest.takeEvents().isEmpty());
        // the host's paddle eases toward where it said it is
        guest.tick(0, false);
        guest.tick(100, false);
        assertTrue(guest.view().theirY() < 60);
    }

    @Test
    void theGuestSendsItsPaddleOnlyWhenItMoved() {
        PongOnline guest = guest();
        assertEquals(json("{\"y\":60}"), guest.tick(0, false).answer());
        assertNull(guest.tick(100, false).answer());
        guest.steer(1);
        assertEquals(json("{\"y\":75}"), guest.tick(200, false).answer());
        assertNull(guest.tick(210, false).answer());
    }

    @Test
    void theHostTakesTheGuestsPaddleAndEndsWithTheScore() {
        PongOnline host = host();
        PongOnline guest = guest();
        host.receive(json("{\"y\":20}"), 0);
        assertEquals(20, host.pong().aiY());
        host.tick(0, false);
        OnlineMatch.Reply reply = null;
        for (int i = 1; i <= PongLogic.TARGET; i++) {
            host.pong().place(PongLogic.W + 10, 60, 100, 0);
            reply = host.tick(i * 20L, false);
        }
        assertEquals(OnlineMatch.Kind.ENDED, reply.kind());
        assertEquals(json("{\"over\":true,\"winner\":0,\"s\":[7,0]}"), reply.answer());
        assertTrue(host.won());
        assertEquals("Final score 7-0", host.reason());
        assertEquals(reply.answer(), host.endingNotice(0));
        assertEquals(OnlineMatch.Kind.ENDED, guest.receive(reply.answer(), 0).kind());
        assertFalse(guest.won());
        assertEquals("Final score 0-7", guest.reason());
    }

    @Test
    void effectsLeftUntakenKeepOnlyTheLatest() {
        PongOnline guest = guest();
        // a ball running along the walls, long after the screen last looked
        guest.receive(json("{\"b\":[150,60,0,900],\"p\":[60,60],\"s\":[0,0],\"w\":false}"), 0);
        for (int i = 0; i <= 200; i++) guest.tick(i * 100L, false);
        guest.receive(json("{\"over\":true,\"winner\":1,\"s\":[0,7]}"), 20_100);
        List<PongLogic.Event> events = guest.takeEvents();
        assertEquals(PongOnline.MAX_EVENTS, events.size());
        // the newest stays: the guest's final point
        assertEquals(PongLogic.Event.PLAYER_SCORES, events.get(events.size() - 1));
        assertEquals(PongLogic.Event.WALL, events.get(0));
        assertTrue(guest.takeEvents().isEmpty());
    }

    @Test
    void dataThatDoesNotFitIsADesync() {
        PongOnline guest = guest();
        assertEquals(OnlineMatch.Kind.ENDED, guest.receive(json("{\"b\":[1,2,3],\"p\":[1,2],\"s\":[0,0],\"w\":false}"), 0).kind());
        assertEquals(OnlineMatch.Ending.DESYNC, guest.ending());
        PongOnline host = host();
        host.receive(json("{\"y\":500}"), 0);
        assertEquals(OnlineMatch.Ending.DESYNC, host.ending());
        PongOnline quiet = host();
        assertEquals(OnlineMatch.Kind.IGNORED, quiet.receive(new JsonObject(), 0).kind());
        assertEquals(OnlineMatch.Ending.NONE, quiet.ending());
    }
}
