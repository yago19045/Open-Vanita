package vanita.client.impl.spotify;

import org.junit.jupiter.api.Test;

import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PkceTest {

    @Test
    void challengeMatchesRfc7636AppendixB() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"));
    }

    @Test
    void verifierUsesOnlyAllowedCharacters() {
        String verifier = Pkce.verifier(new SecureRandom());
        assertTrue(verifier.length() >= 43 && verifier.length() <= 128);
        for (char c : verifier.toCharArray()) assertTrue(Pkce.ALPHABET.indexOf(c) >= 0, "bad character " + c);
    }

    @Test
    void stateIsUrlSafeAndRandom() {
        SecureRandom random = new SecureRandom();
        String a = Pkce.state(random);
        String b = Pkce.state(random);
        assertNotEquals(a, b);
        assertTrue(a.matches("[A-Za-z0-9_-]+"));
    }
}
