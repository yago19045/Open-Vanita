package vanita.client.impl.modules.categories.client;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.*;

class TeamsTest {

    @Test
    void testTeamsProperties() {
        Teams teams = new Teams();
        assertEquals("Teams", teams.getName());
        assertEquals(Module.Category.CLIENT, teams.getCategory());
        assertNotNull(teams.autoFriend);
        assertNotNull(teams.shareCoords);
        assertNotNull(teams.language);
        assertNotNull(teams.roomName);
        assertNotNull(teams.roomPassword);
        assertTrue(teams.autoFriend.get());
        assertFalse(teams.shareCoords.get());
    }

    @Test
    void testRoomConfirmationState() {
        Teams teams = new Teams();
        assertNull(teams.getCurrentRoom());
        assertFalse(teams.isPendingConfirmation());

        // Joining a room with coords triggers safety confirmation
        teams.joinRoom("SecretBase", "1234", true);
        assertTrue(teams.isPendingConfirmation());

        teams.leaveRoom();
        assertFalse(teams.isPendingConfirmation());
        assertNull(teams.getCurrentRoom());
    }
}

