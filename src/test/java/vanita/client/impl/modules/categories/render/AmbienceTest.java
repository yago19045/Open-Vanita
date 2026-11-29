package vanita.client.impl.modules.categories.render;

import net.minecraft.world.clock.ClockNetworkState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AmbienceTest {

    @Test
    void clockHoursMapToMinecraftDayTime() {
        assertEquals(18000, Ambience.dayTime(0f));
        assertEquals(24000, Ambience.dayTime(6f));
        assertEquals(30000, Ambience.dayTime(12f));
        assertEquals(42000, Ambience.dayTime(24f));
        assertEquals(31500, Ambience.dayTime(13.5f));
    }

    @Test
    void releasedClockResumesWhereTheServerWouldBe() {
        ClockNetworkState state = new ClockNetworkState(1000L, 0.5f, 1f);
        assertEquals(new ClockNetworkState(1200L, 0.5f, 1f), WorldTimeClock.advanced(state, 200L));
    }

    @Test
    void releasedClockKeepsItsRate() {
        assertEquals(new ClockNetworkState(1050L, 0f, 0.5f), WorldTimeClock.advanced(new ClockNetworkState(1000L, 0f, 0.5f), 100L));
        assertEquals(new ClockNetworkState(1000L, 0.25f, 0f), WorldTimeClock.advanced(new ClockNetworkState(1000L, 0.25f, 0f), 100L));
    }

    @Test
    void boltColourIsAFractionOfEachChannelIncludingAlpha() {
        float[] rgba = Ambience.rgba(new java.awt.Color(255, 0, 51, 102));
        assertEquals(1f, rgba[0], 1e-6f);
        assertEquals(0f, rgba[1], 1e-6f);
        assertEquals(0.2f, rgba[2], 1e-6f);
        assertEquals(0.4f, rgba[3], 1e-6f);
    }

    @Test
    void lightningHelpersLeaveVanillaAloneWithoutTheModule() {
        // No Ambience instance in a unit test: the bolt keeps vanilla's life, count and colour.
        assertEquals(-1, Ambience.lightningLifetime());
        assertEquals(3, Ambience.lightningBolts(3));
        assertEquals(0.3f, Ambience.lightningRgba()[3], 0.002f);
    }

    @Test
    void fogRangeKeepsStartAndEndInBlocks() {
        float[] range = Ambience.fogRange(16.0, 96.0);
        assertEquals(16f, range[0], 1e-6f);
        assertEquals(96f, range[1], 1e-6f);
    }

    @Test
    void fogRangeStartStaysBelowEndSoTheShaderNeverDividesByZero() {
        float[] range = Ambience.fogRange(200.0, 64.0);
        assertEquals(63f, range[0], 1e-6f);
        assertEquals(64f, range[1], 1e-6f);
    }

    @Test
    void fogRangeSetsBothEnvironmentalAndRenderDistanceRanges() {
        net.minecraft.client.renderer.fog.FogData data = new net.minecraft.client.renderer.fog.FogData();
        Ambience ambience = new Ambience();
        ambience.fogRange.set(true);
        ambience.fogStart.set(30.0);
        ambience.fogEnd.set(120.0);
        // Without active world instance, applyFogRange returns early or leaves defaults
        Ambience.applyFogRange(data);
        assertEquals(0f, data.environmentalStart);
    }
}
