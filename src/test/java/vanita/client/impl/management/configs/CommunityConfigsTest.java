package vanita.client.impl.management.configs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class CommunityConfigsTest {

    @Test
    public void testSanitizeStripsSensitiveKeys() {
        String input = """
            {
                "AutoCrystal": {
                    "Enabled": true,
                    "Range": 5.0
                },
                "DiscordNotifs": {
                    "Webhook": "https://discord.com/api/webhooks/123/secret",
                    "Enabled": true
                },
                "IRC": {
                    "Token": "secret_irc_token_12345",
                    "Password": "mypassword"
                },
                "Auth": {
                    "SecretKey": "supersecret"
                }
            }
            """;

        JsonObject json = JsonParser.parseString(input).getAsJsonObject();
        JsonObject sanitized = CommunityConfigs.sanitize(json);

        assertTrue(sanitized.has("AutoCrystal"), "Should keep AutoCrystal");
        assertTrue(sanitized.getAsJsonObject("AutoCrystal").get("Enabled").getAsBoolean());
        assertEquals(5.0, sanitized.getAsJsonObject("AutoCrystal").get("Range").getAsDouble(), 0.001);

        assertFalse(sanitized.has("IRC"), "Should strip IRC section");
        assertFalse(sanitized.has("Auth"), "Should strip Auth section");

        if (sanitized.has("DiscordNotifs")) {
            JsonObject notifs = sanitized.getAsJsonObject("DiscordNotifs");
            assertFalse(notifs.has("Webhook"), "Should strip Webhook URL");
        }
    }

    @Test
    public void testAuthorNickFallback() {
        String nick = CommunityConfigs.getAuthorNick();
        assertNotNull(nick);
        assertFalse(nick.isBlank());
    }
}
