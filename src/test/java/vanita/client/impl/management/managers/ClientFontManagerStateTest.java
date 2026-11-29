package vanita.client.impl.management.managers;

import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;
import vanita.client.impl.util.font.FontConfig;
import vanita.client.impl.util.font.FontStyle;
import vanita.client.impl.util.font.ShadowMode;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static vanita.client.impl.management.managers.FontManagerState.Decision.*;

class ClientFontManagerStateTest {
    @Test
    void firstEnabledConfigurationReloadsRegardlessOfPreviousStatus() {
        FontConfig config = config();

        assertEquals(RELOAD, FontManagerState.decide(true, null, config, true));
        assertEquals(RELOAD, FontManagerState.decide(true, null, config, false));
    }

    @Test
    void identicalSuccessfulConfigurationKeepsTheAtlas() {
        assertEquals(KEEP, FontManagerState.decide(true, config(), config(), true));
    }

    @Test
    void disabledAlwaysUsesVanillaIncludingAfterFailure() {
        assertEquals(VANILLA, FontManagerState.decide(false, null, config(), false));
        assertEquals(VANILLA, FontManagerState.decide(false, config(), config(), true));
        assertEquals(VANILLA, FontManagerState.decide(false, config(), config(), false));
        assertEquals(VANILLA, FontManagerState.decide(false, null, null, false));
    }

    @Test
    void reenablingAnUnchangedSuccessfulConfigurationReusesTheAtlas() {
        FontConfig previous = config();

        assertEquals(VANILLA, FontManagerState.decide(false, previous, config(), true));
        assertEquals(KEEP, FontManagerState.decide(true, previous, config(), true));
    }

    @Test
    void rasterConfigurationOrGuiScaleChangesRequireReload() {
        List<FontConfig> changes = List.of(
                new FontConfig("SansSerif", 18, FontStyle.Plain, 0, 0, 0, 0, ShadowMode.Default, 0.5f, 2),
                new FontConfig("Verdana", 24, FontStyle.Plain, 0, 0, 0, 0, ShadowMode.Default, 0.5f, 2),
                new FontConfig("Verdana", 18, FontStyle.Bold, 0, 0, 0, 0, ShadowMode.Default, 0.5f, 2),
                new FontConfig("Verdana", 18, FontStyle.Plain, 0, 0, 0, 0, ShadowMode.Default, 0.5f, 3),
                new FontConfig("Verdana", 18, FontStyle.Plain, false, 0, 0, 0, 0, ShadowMode.Default, 0.5f, 2)
        );

        for (FontConfig next : changes) {
            assertEquals(RELOAD, FontManagerState.decide(true, config(), next, true), next.toString());
        }
    }

    @Test
    void drawingSettingsKeepTheAtlasAndDoNotRetryFailedRasterConfiguration() {
        List<FontConfig> changes = List.of(
                new FontConfig("Verdana", 18, FontStyle.Plain, 1, 0, 0, 0, ShadowMode.Default, 0.5f, 2),
                new FontConfig("Verdana", 18, FontStyle.Plain, 0, 1, 0, 0, ShadowMode.Default, 0.5f, 2),
                new FontConfig("Verdana", 18, FontStyle.Plain, 0, 0, 1, 0, ShadowMode.Default, 0.5f, 2),
                new FontConfig("Verdana", 18, FontStyle.Plain, 0, 0, 0, 1, ShadowMode.Default, 0.5f, 2),
                new FontConfig("Verdana", 18, FontStyle.Plain, 0, 0, 0, 0, ShadowMode.None, 0.5f, 2),
                new FontConfig("Verdana", 18, FontStyle.Plain, 0, 0, 0, 0, ShadowMode.Default, -0.5f, 2));
        for (FontConfig next : changes) {
            assertEquals(KEEP, FontManagerState.decide(true, config(), next, true), next.toString());
            assertEquals(VANILLA, FontManagerState.decide(true, config(), next, false), next.toString());
        }
    }

    @Test
    void failedConfigurationStaysVanillaUntilConfigurationChanges() {
        FontConfig failed = config();

        assertEquals(VANILLA, FontManagerState.decide(true, failed, config(), false));
        assertEquals(VANILLA, FontManagerState.decide(false, failed, config(), false));
        assertEquals(VANILLA, FontManagerState.decide(true, failed, config(), false));
        assertEquals(RELOAD, FontManagerState.decide(true, failed,
                new FontConfig("SansSerif", 18, FontStyle.Plain, 0, 0, 0, 0, ShadowMode.Default, 0.5f, 2), false));
    }

    @Test
    void shadowDarkensRgbWithoutChangingAnyAlphaBits() {
        assertEquals(0x80201008, ClientFontManager.darken(0x80804020));
        assertEquals(0x003F3F3F, ClientFontManager.darken(0x00FFFFFF));
        assertEquals(0xFF000000, ClientFontManager.darken(0xFF030201));
    }

    @Test
    void customShadowDarkensExplicitStyleColorsAndKeepsFormatting() {
        Style original = Style.EMPTY.withColor(0x804020).withBold(true).withItalic(true)
                .withUnderlined(true).withShadowColor(0xFF123456);
        FormattedCharSequence text = FormattedCharSequence.composite(
                FormattedCharSequence.codepoint('A', original),
                FormattedCharSequence.codepoint(0x1F600, Style.EMPTY));
        List<Style> styles = new ArrayList<>();
        List<Integer> codePoints = new ArrayList<>();

        ClientFontManager.shadowText(text).accept((index, style, codePoint) -> {
            styles.add(style);
            codePoints.add(codePoint);
            return true;
        });

        assertEquals(List.of((int) 'A', 0x1F600), codePoints);
        assertEquals(0x201008, styles.getFirst().getColor().getValue());
        assertTrue(styles.getFirst().isBold());
        assertTrue(styles.getFirst().isItalic());
        assertTrue(styles.getFirst().isUnderlined());
        assertEquals(Style.NO_SHADOW, styles.getFirst().getShadowColor());
        assertNull(styles.getLast().getColor());
        assertEquals(0x804020, original.getColor().getValue());
        assertEquals(0xFF123456, original.getShadowColor());
    }

    @Test
    void disablingNativeShadowOverridesExplicitStyleShadowWithoutChangingTextColor() {
        Style original = Style.EMPTY.withColor(0x123456).withShadowColor(0x80FFFFFF);
        List<Style> styles = new ArrayList<>();

        ClientFontManager.withoutShadow(FormattedCharSequence.codepoint('A', original))
                .accept((index, style, codePoint) -> {
                    styles.add(style);
                    return true;
                });

        assertEquals(0x123456, styles.getFirst().getColor().getValue());
        assertEquals(Style.NO_SHADOW, styles.getFirst().getShadowColor());
        assertEquals(0x80FFFFFF, original.getShadowColor());
    }

    private static FontConfig config() {
        return new FontConfig("Verdana", 18, FontStyle.Plain, 0, 0, 0, 0,
                ShadowMode.Default, 0.5f, 2);
    }
}
