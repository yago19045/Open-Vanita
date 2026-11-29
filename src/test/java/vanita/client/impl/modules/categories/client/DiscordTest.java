package vanita.client.impl.modules.categories.client;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class DiscordTest {

    @Test
    void theFirstLineGoesOnTopAndTheRestShareTheSecond() {
        JsonObject activity = Discord.activity(Discord.DEFAULT_IMAGE,
                List.of("Vanita on top", "VEnus3424", "Playing on pvp.fish"), 1234L, null, null);
        assertEquals(Discord.DEFAULT_IMAGE, activity.getAsJsonObject("assets").get("large_image").getAsString());
        assertEquals("Vanita on top", activity.get("details").getAsString());
        assertEquals("VEnus3424 • Playing on pvp.fish", activity.get("state").getAsString());
        assertEquals(1234L, activity.getAsJsonObject("timestamps").get("start").getAsLong());
    }

    @Test
    void blankLinesAreSkippedSoTheNextOneMovesUp() {
        JsonObject activity = Discord.activity("vanita", Arrays.asList("", null, "Singleplayer"), 0, null, null);
        assertEquals("Singleplayer", activity.get("details").getAsString());
        assertFalse(activity.has("state"));
        assertFalse(activity.has("timestamps"));
    }

    @Test
    void theHeadIsTheSmallImageWithTheNickOnHover() {
        JsonObject assets = Discord.activity("vanita", List.of(), 0, "https://mc-heads.net/avatar/x/64", "VEnus3424")
                .getAsJsonObject("assets");
        assertEquals("https://mc-heads.net/avatar/x/64", assets.get("small_image").getAsString());
        assertEquals("VEnus3424", assets.get("small_text").getAsString());
    }

    @Test
    void noImageAndNoHeadLeaveTheAssetsOut() {
        assertFalse(Discord.activity(" ", List.of(), 0, null, null).has("assets"));
    }

    @Test
    void aLineTooLongForDiscordIsCut() {
        String state = Discord.activity("", List.of("ab", "x".repeat(300)), 0, null, null).get("state").getAsString();
        assertEquals(Discord.MAX_LINE, state.length());
    }

    @Test
    void theSameSettingsGiveAnEqualActivitySoNothingIsResent() {
        assertEquals(Discord.activity("vanita", List.of("ab"), 5, null, null), Discord.activity("vanita", List.of("ab"), 5, null, null));
    }
}
