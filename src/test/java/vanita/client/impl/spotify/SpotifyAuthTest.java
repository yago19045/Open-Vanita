package vanita.client.impl.spotify;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotifyAuthTest {

    @Test
    void authorizeUrlCarriesEveryParameterEncoded() {
        String url = SpotifyAuth.authorizeUrl("abc123", "chal-_", "st8");
        assertTrue(url.startsWith("https://accounts.spotify.com/authorize?"));
        Map<String, String> query = SpotifyAuth.parseQuery(url.substring(url.indexOf('?') + 1));
        assertEquals("code", query.get("response_type"));
        assertEquals("abc123", query.get("client_id"));
        assertEquals("http://127.0.0.1:43821/callback", query.get("redirect_uri"));
        assertEquals("S256", query.get("code_challenge_method"));
        assertEquals("chal-_", query.get("code_challenge"));
        assertEquals(SpotifyAuth.SCOPES, query.get("scope"));
        assertEquals("st8", query.get("state"));
        assertTrue(url.contains("redirect_uri=http%3A%2F%2F127.0.0.1%3A43821%2Fcallback"));
        assertTrue(url.contains("user-read-playback-state%20user-modify-playback-state"));
        assertFalse(url.contains("+"));
    }

    @Test
    void callbackWithWrongStateIsRejected() {
        SpotifyAuth.Callback callback = SpotifyAuth.validate(Map.of("code", "x", "state", "bad"), "good");
        assertNull(callback.code());
        assertEquals("Login failed: state mismatch", callback.error());
    }

    @Test
    void callbackWithTheRightStateGivesTheCode() {
        SpotifyAuth.Callback callback = SpotifyAuth.validate(Map.of("code", "x", "state", "good"), "good");
        assertEquals("x", callback.code());
        assertNull(callback.error());
    }

    @Test
    void deniedConsentIsACancel() {
        SpotifyAuth.Callback callback = SpotifyAuth.validate(Map.of("error", "access_denied", "state", "good"), "good");
        assertNull(callback.code());
        assertEquals("Login cancelled", callback.error());
    }

    @Test
    void tokensKeepTheOldRefreshTokenWhenNoneComesBack() {
        SpotifyAuth.Tokens tokens = SpotifyAuth.parseTokens("{\"access_token\":\"a\",\"expires_in\":3600}", "old", 1000);
        assertEquals("a", tokens.access());
        assertEquals("old", tokens.refresh());
        assertEquals(3_601_000, tokens.expiresAtMs());
    }

    @Test
    void tokensTakeANewRefreshToken() {
        SpotifyAuth.Tokens tokens = SpotifyAuth.parseTokens(
                "{\"access_token\":\"a\",\"refresh_token\":\"new\",\"expires_in\":60}", "old", 0);
        assertEquals("new", tokens.refresh());
        assertEquals(60_000, tokens.expiresAtMs());
    }
}
