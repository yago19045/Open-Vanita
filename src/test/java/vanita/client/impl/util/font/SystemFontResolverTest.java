package vanita.client.impl.util.font;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SystemFontResolverTest {

    @Test
    void resolvesInstalledFamilyWithoutCaseSensitivity() {
        SystemFontResolver resolver = new SystemFontResolver(List.of("Display Family", "Verdana"));
        FontConfig config = new FontConfig("display family", 18, FontStyle.BoldItalic, 0, 0, 0, 0,
                ShadowMode.Default, 0.5f, 2);

        assertEquals("Display Family", resolver.resolveFamily("display family"));

        SystemFontResolver.ResolvedFonts fonts = resolver.resolve(config);

        assertEquals("Display Family", fonts.primary().getName());
        assertEquals(Font.BOLD | Font.ITALIC, fonts.primary().getStyle());
        // size / 2 * guiScale 2
        assertEquals(18.0f, fonts.primary().getSize2D());
        assertEquals(22.5f, resolver.resolve(config, 2.5f).primary().getSize2D());
    }

    @Test
    void fallsBackToVerdanaWhenRequestedFamilyIsMissing() {
        SystemFontResolver resolver = new SystemFontResolver(List.of("Verdana"));
        FontConfig config = new FontConfig("Missing", 18, FontStyle.Plain, 0, 0, 0, 0,
                ShadowMode.None, 0.5f, 1);

        assertEquals("Verdana", resolver.resolve(config).primary().getName());
    }

    @Test
    void fallsBackToSansSerifWhenVerdanaIsUnavailable() {
        SystemFontResolver resolver = new SystemFontResolver(List.of("Display Family"));

        assertEquals(Font.SANS_SERIF, resolver.resolveFamily("Missing"));
    }

    @Test
    void mapsCombinedStyleToAwt() {
        assertEquals(Font.BOLD | Font.ITALIC, FontStyle.BoldItalic.awtStyle());
    }

    @Test
    void resolvesAFontThatCanDisplayRequestedCodePoint() {
        SystemFontResolver resolver = new SystemFontResolver(List.of("SansSerif"));
        FontConfig config = new FontConfig("Missing", 18, FontStyle.Plain, 0, 0, 0, 0,
                ShadowMode.None, 0.5f, 1);

        Font font = resolver.resolve(config).forCodePoint('A');

        assertTrue(font.canDisplay('A'));
    }
}
