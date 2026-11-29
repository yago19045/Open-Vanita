package vanita.client.impl.spotify;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.FAILED;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.NOT_FOUND;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.NOT_REGISTERED;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.NO_CONTENT;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.NO_DEVICE;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.OK;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.PREMIUM;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.RATE_LIMITED;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.RESTRICTED;
import static vanita.client.impl.spotify.SpotifyApi.Outcome.UNAUTHORIZED;

class SpotifyApiTest {

    @Test
    void successCodes() {
        assertEquals(OK, SpotifyApi.classify(200, "{}"));
        assertEquals(NO_CONTENT, SpotifyApi.classify(204, ""));
        assertTrue(OK.ok());
        assertTrue(NO_CONTENT.ok());
        assertFalse(PREMIUM.ok());
    }

    @Test
    void errorCodes() {
        assertEquals(UNAUTHORIZED, SpotifyApi.classify(401, "{}"));
        assertEquals(PREMIUM, SpotifyApi.classify(403,
                "{\"error\":{\"status\":403,\"message\":\"Player command failed: Premium required\",\"reason\":\"PREMIUM_REQUIRED\"}}"));
        assertEquals(NOT_REGISTERED, SpotifyApi.classify(403, "User not registered in the Developer Dashboard"));
        assertEquals(RESTRICTED, SpotifyApi.classify(403, "{\"error\":{\"message\":\"Player command failed: Restriction violated\"}}"));
        assertEquals(NO_DEVICE, SpotifyApi.classify(404,
                "{\"error\":{\"status\":404,\"message\":\"Player command failed: No active device found\",\"reason\":\"NO_ACTIVE_DEVICE\"}}"));
        assertEquals(NOT_FOUND, SpotifyApi.classify(404, "{\"error\":{\"status\":404,\"message\":\"Resource not found\"}}"));
        assertEquals(RATE_LIMITED, SpotifyApi.classify(429, ""));
        assertEquals(FAILED, SpotifyApi.classify(500, ""));
        assertEquals(FAILED, SpotifyApi.classify(502, null));
    }

    @Test
    void premiumMessageIsTheSpecText() {
        assertEquals("Spotify Premium is required to control playback", SpotifyApi.message(PREMIUM));
        assertEquals("Open Spotify on your PC or phone", SpotifyApi.message(NO_DEVICE));
        assertEquals("", SpotifyApi.message(OK));
    }
}
