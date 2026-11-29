package vanita.client.impl.util.render;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class FullBrightLightmapTest {
    /** Overworld-like AMBIENT_LIGHT_COLOR; 26.3 puts the dimension's ambient light here instead of a mix factor. */
    private static final Vector3f AMBIENT = new Vector3f(0.05f);

    @Test
    void reproducesOldGammaDarkeningWhenLightningRaisesSkyLight() {
        // Vanilla 26.3 lightmap.fsh with a blue sky tint and BrightnessFactor 32.6 (an unrestricted gamma):
        // once lightning pushes a sky channel past saturation, more light makes the red channel darker.
        Vector3f before = shade(new Vector3f(), new Vector3f(0.6f, 0.7f, 0.8f), 0f, 0f, 0f, 32.6f);
        Vector3f flash = shade(new Vector3f(), new Vector3f(0.8f, 0.9f, 1.1f), 0f, 0f, 0f, 32.6f);
        assertTrue(flash.x < before.x - 0.1f);
    }

    @Test
    void supportedStrengthsStayBoundedAndNeverDarkenTheInput() {
        for (double strength : new double[]{1, 2, 16, 32.6, 100}) {
            float floor = FullBrightLightmap.ambientFloor(strength);
            for (int step = 0; step <= 100; step++) {
                float sky = step / 100.0f;
                Vector3f skyLight = new Vector3f(0.8f * sky, 0.9f * sky, sky);
                Vector3f result = shade(AMBIENT, skyLight, floor, 0f, 0f, FullBrightLightmap.BRIGHTNESS);
                // Vanilla at its brightest setting ("Bright", BrightnessFactor 1) with the same light.
                Vector3f vanilla = shade(AMBIENT, skyLight, 0f, 0f, 0f, 1f);
                assertTrue(result.isFinite());
                assertTrue(result.x >= vanilla.x - 1e-6f);
                assertTrue(result.y >= vanilla.y - 1e-6f);
                assertTrue(result.z >= vanilla.z - 1e-6f);
                assertTrue(result.x <= 1 && result.y <= 1 && result.z <= 1);
            }
        }
    }

    @Test
    void reportedGammaKeepsTerrainBrightAndNeutralDuringFlash() {
        float floor = FullBrightLightmap.ambientFloor(32.6);
        Vector3f before = shade(AMBIENT, new Vector3f(0.6f, 0.7f, 0.8f), floor, 0f, 0f, FullBrightLightmap.BRIGHTNESS);
        Vector3f flash = shade(AMBIENT, new Vector3f(0.8f, 0.9f, 1.0f), floor, 0f, 0f, FullBrightLightmap.BRIGHTNESS);
        assertEquals(before, flash);
        assertEquals(before.x, before.y);
        assertEquals(before.y, before.z);
        assertTrue(before.x >= 0.98f);
    }

    @Test
    void keepsABrighterVanillaAmbientFactorAndFullBrightness() {
        assertEquals(0.5f, FullBrightLightmap.ambientLightFactor(0.1f, 2));
        // The nether's own ambient light (or any brighter value) is never lowered.
        assertEquals(0.8f, FullBrightLightmap.ambientLightFactor(0.8f, 2));
        assertEquals(0f, FullBrightLightmap.ambientLightFactor(0f, 1));
        assertEquals(0f, FullBrightLightmap.ambientFloor(Double.NaN));
        assertEquals(1.0f, FullBrightLightmap.BRIGHTNESS);
    }

    @Test
    void darknessAndBossDarkeningKeepWorkingUnderFullBright() {
        float floor = FullBrightLightmap.ambientFloor(2);
        Vector3f sky = new Vector3f(0.3f, 0.35f, 0.4f);
        Vector3f plain = shade(AMBIENT, sky, floor, 0f, 0f, FullBrightLightmap.BRIGHTNESS);
        Vector3f darkness = shade(AMBIENT, sky, floor, 0.5f, 0f, FullBrightLightmap.BRIGHTNESS);
        Vector3f boss = shade(AMBIENT, sky, floor, 0f, 1f, FullBrightLightmap.BRIGHTNESS);
        // 26.3's lightmap applies both effects unconditionally, and the floor goes in before them, so they still darken.
        assertTrue(darkness.x < plain.x - 0.1f);
        assertTrue(boss.y < plain.y - 0.05f);
    }

    @Test
    void fullBrightShaderKeepsVanillaLayoutWithTheFloorInThePadding() throws IOException {
        String source;
        try (InputStream stream = FullBrightLightmapTest.class.getResourceAsStream("/assets/vanita/shaders/core/lightmap_fullbright.fsh")) {
            assertNotNull(stream);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher block = Pattern.compile("uniform LightmapInfo \\{([^}]*)}").matcher(source);
        assertTrue(block.find());
        List<String> members = new ArrayList<>();
        Matcher member = Pattern.compile("(float|vec3) (\\w+);").matcher(block.group(1));
        while (member.find()) members.add(member.group(1) + " " + member.group(2));
        // Vanilla 26.3's LightmapInfo (Lightmap.render writes six floats, then four vec3s), plus one float at offset
        // 24: std140 padding before the first vec3, which Std140Builder.putVec3 skips by aligning to 16, so every
        // vanilla offset is unchanged.
        assertEquals(List.of("float SkyFactor", "float BlockFactor", "float NightVisionFactor", "float DarknessScale",
                "float BossOverlayWorldDarkeningFactor", "float BrightnessFactor", "float AmbientFloor",
                "vec3 BlockLightTint", "vec3 SkyLightColor", "vec3 AmbientColor", "vec3 NightVisionColor"), members);
    }

    /**
     * Numeric reproduction of Vanita's lightmap_fullbright.fsh (vanilla 26.3 lightmap.fsh plus the AmbientFloor mix)
     * with no block light and no night vision, including the clamp applied when storing the RGBA8 lightmap.
     * {@code floor} 0 is vanilla's shader.
     */
    private static Vector3f shade(Vector3f ambient, Vector3f sky, float floor, float darkness, float bossDarkening,
                                  float brightness) {
        Vector3f color = new Vector3f(ambient).lerp(new Vector3f(1), floor).add(sky);
        color.lerp(new Vector3f(color).mul(0.7f, 0.6f, 0.6f), bossDarkening);
        color.sub(darkness, darkness, darkness);
        color.max(new Vector3f()).min(new Vector3f(1));
        float max = Math.max(color.x, Math.max(color.y, color.z));
        float inverted = 1 - max;
        float scaled = 1 - inverted * inverted * inverted * inverted;
        Vector3f corrected = max > 0 ? new Vector3f(color).mul(scaled / max) : new Vector3f();
        color.lerp(corrected, brightness);
        return color.max(new Vector3f()).min(new Vector3f(1));
    }
}
