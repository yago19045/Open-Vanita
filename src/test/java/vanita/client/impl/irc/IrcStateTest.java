package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IrcStateTest {
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    @Test
    void tracksJoinUpdatePart() {
        IrcState state = new IrcState();
        state.apply(new IrcProtocol.Online(List.of(new IrcProtocol.IrcUser("ana", A, "Ana"))));
        assertTrue(state.hasUuid(A));
        state.apply(new IrcProtocol.Join(new IrcProtocol.IrcUser("bo", null, "Bo")));
        assertEquals(2, state.users().size());
        state.apply(new IrcProtocol.Update(new IrcProtocol.IrcUser("ana", B, "Alt")));
        assertFalse(state.hasUuid(A));
        assertTrue(state.hasUuid(B));
        assertEquals("Alt", state.byConta("ana").nick());
        state.apply(new IrcProtocol.Part(new IrcProtocol.IrcUser("ana", B, "Alt")));
        assertFalse(state.hasUuid(B));
        assertNull(state.byConta("ana"));
    }

    @Test
    void onlineReplacesEverythingAndClearEmpties() {
        IrcState state = new IrcState();
        state.apply(new IrcProtocol.Join(new IrcProtocol.IrcUser("old", A, "Old")));
        state.apply(new IrcProtocol.Online(List.of(new IrcProtocol.IrcUser("new", B, "New"))));
        assertFalse(state.hasUuid(A));
        state.clear();
        assertTrue(state.users().isEmpty());
        assertFalse(state.hasUuid(null));
    }
}
