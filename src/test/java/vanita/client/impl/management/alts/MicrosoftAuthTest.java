package vanita.client.impl.management.alts;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MicrosoftAuthTest {

    @Test
    void formEncodesKeysAndValues() {
        assertEquals("a=1&scope=service%3A%3Ax+y", MicrosoftAuth.form("a", "1", "scope", "service::x y"));
        assertEquals("", MicrosoftAuth.form());
    }

    @Test
    void dashedTurnsAProfileIdIntoAUuid() {
        UUID id = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        assertEquals(id, MicrosoftAuth.dashed("069a79f444e94726a5befca90e38aaf5"));
        assertEquals(id, MicrosoftAuth.dashed("069a79f4-44e9-4726-a5be-fca90e38aaf5"));
    }

    @Test
    void xstsErrorsReadAsSentences() {
        assertEquals("This account has no Xbox profile. Create one at xbox.com first.", MicrosoftAuth.xstsError("2148916233"));
        assertEquals("Xbox Live is not available in this account's country.", MicrosoftAuth.xstsError("2148916235"));
        assertEquals("This is a child account. Add it to a family first.", MicrosoftAuth.xstsError("2148916238"));
        assertEquals("Xbox Live refused the sign-in.", MicrosoftAuth.xstsError(""));
        assertEquals("Xbox Live refused the sign-in.", MicrosoftAuth.xstsError(null));
    }

    @Test
    void theRefreshAsksForTheSignInScope() {
        String form = MicrosoftAuth.refreshForm("abc");
        assertTrue(form.contains("scope=service%3A%3Auser.auth.xboxlive.com%3A%3AMBI_SSL"));
        assertTrue(form.contains("grant_type=refresh_token"));
        assertTrue(form.contains("refresh_token=abc"));
    }
}
