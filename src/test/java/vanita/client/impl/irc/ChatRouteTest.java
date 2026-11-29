package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChatRouteTest {
    @Test
    void prefixGoesToIrcWithoutIt() {
        assertEquals(new ChatRoute.Decision(true, "oi pessoal"), ChatRoute.decide("# oi pessoal", "#", ".", false));
    }

    @Test
    void ircModeSendsEverythingButCommands() {
        assertEquals(new ChatRoute.Decision(true, "oi"), ChatRoute.decide("oi", "#", ".", true));
        assertEquals(new ChatRoute.Decision(false, ".friend list"), ChatRoute.decide(".friend list", "#", ".", true));
    }

    @Test
    void serverModeLeavesNormalMessages() {
        assertEquals(new ChatRoute.Decision(false, "gg"), ChatRoute.decide("gg", "#", ".", false));
        assertEquals(new ChatRoute.Decision(false, "#tag"), ChatRoute.decide("#tag", "", ".", false));
    }

    @Test
    void mentionsAreWholeWordsIgnoringCase() {
        assertTrue(ChatRoute.mentions("hey Ana, gg", "ana"));
        assertFalse(ChatRoute.mentions("banana", "ana"));
        assertFalse(ChatRoute.mentions("hey", ""));
    }
}
