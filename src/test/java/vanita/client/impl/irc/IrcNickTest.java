package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IrcNickTest {
    @Test
    void keepsAValidName() {
        assertEquals("Steve_123", IrcNick.clean("Steve_123"));
    }

    @Test
    void dropsWhatTheHubRefuses() {
        assertEquals("ana", IrcNick.clean("a-n.a"));
        assertEquals("Jos", IrcNick.clean("José"));
        assertEquals("ab", IrcNick.clean("a b"));
    }

    @Test
    void cutsTo16() {
        assertEquals("abcdefghijklmnop", IrcNick.clean("abcdefghijklmnopqrstu"));
        assertEquals("abcdefghijklmnop", IrcNick.clean("-abcdefghijklmnopqrstu"));
    }

    @Test
    void fallsBackWhenNothingIsLeft() {
        assertEquals("Player", IrcNick.clean(""));
        assertEquals("Player", IrcNick.clean("§§--"));
        assertEquals("Player", IrcNick.clean(null));
    }

    @Test
    void alwaysMatchesTheHubRule() {
        for (String name : new String[]{"", "x", "ÄÖÜ", "a".repeat(40), "name with spaces", "日本語"}) {
            assertEquals(true, IrcNick.clean(name).matches("[A-Za-z0-9_]{1,16}"), name);
        }
    }
}
