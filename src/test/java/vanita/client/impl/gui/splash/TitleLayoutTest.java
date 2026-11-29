package vanita.client.impl.gui.splash;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TitleLayoutTest {
    @Test
    void rolesByTranslationKey() {
        assertEquals(TitleLayout.Role.SINGLEPLAYER, TitleLayout.role("menu.singleplayer", null));
        assertEquals(TitleLayout.Role.MULTIPLAYER, TitleLayout.role("menu.multiplayer", null));
        assertEquals(TitleLayout.Role.REALMS, TitleLayout.role("menu.online", null));
        assertEquals(TitleLayout.Role.OPTIONS, TitleLayout.role("menu.options", null));
        assertEquals(TitleLayout.Role.QUIT, TitleLayout.role("menu.quit", null));
        assertEquals(TitleLayout.Role.LANGUAGE, TitleLayout.role("options.language", null));
        assertEquals(TitleLayout.Role.ACCESSIBILITY, TitleLayout.role("options.accessibility", null));
        assertEquals(TitleLayout.Role.OTHER, TitleLayout.role("title.credits", null));
    }

    @Test
    void altsByLiteral() {
        assertEquals(TitleLayout.Role.ALTS, TitleLayout.role(null, "Alts"));
        assertEquals(TitleLayout.Role.OTHER, TitleLayout.role(null, "Mods"));
    }
}
