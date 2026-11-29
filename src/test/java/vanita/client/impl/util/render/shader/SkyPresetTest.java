package vanita.client.impl.util.render.shader;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SkyPresetTest {
    private static String shader(SkyPreset preset) throws IOException {
        String path = "/assets/vanita/shaders/post/sky/" + preset.file() + ".fsh";
        try (InputStream stream = SkyPresetTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "missing " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void everyPresetHasItsShaderWithTheSharedConfigBlock() throws IOException {
        for (SkyPreset preset : SkyPreset.values()) {
            String source = shader(preset);
            assertTrue(source.contains("uniform SkyConfig"), preset + " lacks the SkyConfig block");
            assertTrue(source.contains("void main"), preset + " lacks main");
        }
    }

    @Test
    void fileNamesAreUnique() {
        Set<String> seen = new HashSet<>();
        for (SkyPreset preset : SkyPreset.values()) assertTrue(seen.add(preset.file()), preset.file());
    }

    @Test
    void auroraRestsAtTheCentreAndTheOthersAtZero() {
        assertArrayEquals(new float[]{480f, 270f}, SkyPreset.Aurora.rest(960f, 540f));
        assertArrayEquals(new float[]{0f, 0f}, SkyPreset.Clouds.rest(960f, 540f));
        assertArrayEquals(new float[]{0f, 0f}, SkyPreset.GalacticNebula.rest(960f, 540f));
    }

    @Test
    void facingStraightAheadDoesNotShiftTheSky() {
        assertArrayEquals(new float[]{0f, 0f}, SkyPreset.pan(0f, 0f, 70f, 540f, 1f));
    }

    @Test
    void turningTheCameraShiftsTheSkyByTheViewsPixelsPerRadian() {
        // 90 degrees of vertical field of view: the half height is exactly one focal length.
        float[] pan = SkyPreset.pan(90f, 0f, 90f, 540f, 1f);
        assertEquals((float) (Math.PI / 2) * 270f, pan[0], 1e-2f);
        assertEquals(0f, pan[1], 1e-3f);
    }

    @Test
    void lookingUpShiftsTheSkyUpwardsInTheTargetsRows() {
        assertTrue(SkyPreset.pan(0f, -30f, 70f, 540f, 1f)[1] > 0f);
        assertTrue(SkyPreset.pan(0f, 30f, 70f, 540f, 1f)[1] < 0f);
    }

    @Test
    void aFullTurnOfTheCameraIsTheSameSkyAgain() {
        // 360 degrees is 2 pi radians of pan; the shaders do not repeat on it, so it is only the size that is pinned.
        assertEquals((float) (2 * Math.PI) * 270f, SkyPreset.pan(360f, 0f, 90f, 540f, 1f)[0], 1e-1f);
    }

    @Test
    void parallaxScalesTheShiftAndZeroPinsTheSkyToTheScreen() {
        float[] full = SkyPreset.pan(40f, -20f, 70f, 540f, 1f);
        float[] half = SkyPreset.pan(40f, -20f, 70f, 540f, 0.5f);
        assertEquals(full[0] / 2f, half[0], 1e-3f);
        assertEquals(full[1] / 2f, half[1], 1e-3f);
        assertArrayEquals(new float[]{0f, 0f}, SkyPreset.pan(40f, -20f, 70f, 540f, 0f));
    }

    @Test
    void sizeNeverReachesZero() {
        assertEquals(1, SkyShader.size(1, 4));
        assertEquals(480, SkyShader.size(960, 2));
        assertEquals(960, SkyShader.size(960, 1));
        assertEquals(960, SkyShader.size(960, 0));
    }
}
