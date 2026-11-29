package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ClickRouteTest {
    private static final String ID = "0f0e0d0c-0b0a-4908-8706-050403020100";

    @Test
    void onlyTheInviteAndMatchCommandsStayHere() {
        assertEquals("irc aceitar " + ID, ClickRoute.clientCommand(".irc aceitar " + ID, "."));
        assertEquals("irc aceitar " + ID, ClickRoute.clientCommand("/.irc aceitar " + ID, "."));
        assertEquals("irc recusar " + ID, ClickRoute.clientCommand(".irc recusar " + ID, "."));
        assertEquals("irc partida", ClickRoute.clientCommand("-irc partida", "-"));
        assertNull(ClickRoute.clientCommand("/spawn", "."));
        assertNull(ClickRoute.clientCommand("spawn", "."));
    }

    @Test
    void anyOtherClientCommandGoesToTheServer() {
        assertNull(ClickRoute.clientCommand(".webhook set x", "."));
        assertNull(ClickRoute.clientCommand(".irc", "."));
        assertNull(ClickRoute.clientCommand(".config", "."));
        assertNull(ClickRoute.clientCommand(".irc aceitar notauuid", "."));
        assertNull(ClickRoute.clientCommand(".irc aceitar " + ID + " extra", "."));
        assertNull(ClickRoute.clientCommand(".irc aceitar " + ID.toUpperCase(), "."));
        assertNull(ClickRoute.clientCommand(".irc partida x", "."));
    }
}
