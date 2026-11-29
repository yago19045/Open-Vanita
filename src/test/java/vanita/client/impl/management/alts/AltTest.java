package vanita.client.impl.management.alts;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AltTest {

    @Test
    void offlineUuidIsWhatAnOfflineModeServerComputes() {
        Alt alt = Alt.offline("Steve");
        assertEquals(Alt.Type.OFFLINE, alt.getType());
        assertEquals(UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(StandardCharsets.UTF_8)), alt.getUuid());
    }

    @Test
    void validNameIsThreeToSixteenWordCharacters() {
        assertFalse(Alt.validName("ab"));
        assertTrue(Alt.validName("abc"));
        assertTrue(Alt.validName("a234567890123456"));
        assertFalse(Alt.validName("a2345678901234567"));
        assertTrue(Alt.validName("Steve_01"));
        assertFalse(Alt.validName("Ste ve"));
        assertFalse(Alt.validName("Stéve"));
        assertFalse(Alt.validName(null));
    }

    @Test
    void onlyAMicrosoftAltWithoutAccessTokenNeedsRefresh() {
        assertFalse(Alt.offline("Steve").needsRefresh());
        Alt ms = new Alt(Alt.Type.MICROSOFT, "Alex", UUID.randomUUID());
        assertTrue(ms.needsRefresh());
        ms.setAccessToken("token");
        assertFalse(ms.needsRefresh());
    }
}
