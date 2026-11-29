package vanita.client.impl.seedmap;

import net.minecraft.world.level.levelgen.WorldgenRandom;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeedBasicsTest {

    @Test
    void seedsParseTheWayTheGameDoes() {
        assertEquals(123L, SeedParser.parse("123"));
        assertEquals(-5L, SeedParser.parse("  -5 "));
        assertEquals(Long.MAX_VALUE, SeedParser.parse("9223372036854775807"));
        assertEquals((long) "hello".hashCode(), SeedParser.parse("hello"));
        assertNull(SeedParser.parse(""));
        assertNull(SeedParser.parse("   "));
        assertNull(SeedParser.parse(null));
    }

    @Test
    void slimeChunksMatchVanilla() {
        for (long seed : new long[]{0L, 123456789L, -4172144997902289642L}) {
            for (int cx = -40; cx <= 40; cx++) {
                for (int cz = -40; cz <= 40; cz++) {
                    boolean vanilla = WorldgenRandom.seedSlimeChunk(cx, cz, seed, 987234911L).nextInt(10) == 0;
                    assertEquals(vanilla, SlimeChunks.isSlime(seed, cx, cz), "chunk " + cx + "," + cz + " seed " + seed);
                }
            }
        }
    }

    @Test
    void twentyGatewaysOnTheRing() {
        List<EndGateways.Gateway> gateways = EndGateways.of(123456789L);
        assertEquals(20, gateways.size());
        Set<String> places = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            EndGateways.Gateway g = gateways.get(i);
            assertEquals(i + 1, g.order());
            double distance = Math.sqrt((double) g.x() * g.x() + (double) g.z() * g.z());
            assertTrue(distance > 94 && distance < 98, "distance " + distance);
            places.add(g.x() + "," + g.z());
        }
        assertEquals(20, places.size());
        assertEquals(gateways, EndGateways.of(123456789L));
        assertNotEquals(gateways, EndGateways.of(987654321L));
    }

    @Test
    void structureTypesComeFromVanillaIds() {
        assertEquals(StructureType.VILLAGE, StructureType.of("village_plains"));
        assertEquals(StructureType.VILLAGE, StructureType.of("village_snowy"));
        assertEquals(StructureType.RUINED_PORTAL, StructureType.of("ruined_portal_nether"));
        assertEquals(StructureType.JUNGLE_TEMPLE, StructureType.of("jungle_pyramid"));
        assertEquals(StructureType.MINESHAFT, StructureType.of("mineshaft_mesa"));
        assertEquals(StructureType.BASTION, StructureType.of("bastion_remnant"));
        assertNull(StructureType.of("nether_fossil"));
        assertTrue(StructureType.RUINED_PORTAL.in(Dim.NETHER));
        assertTrue(StructureType.RUINED_PORTAL.in(Dim.OVERWORLD));
        assertFalse(StructureType.VILLAGE.in(Dim.NETHER));
        for (StructureType type : StructureType.values()) {
            assertFalse(type.label.isEmpty());
            assertEquals(1, Integer.bitCount(type.maxZoom), type + " zoom is a power of two");
        }
    }

    @Test
    void foundMeasuresDistance() {
        assertEquals(5.0, new Found(StructureType.VILLAGE, 3, 4, 0).distance(0, 0), 1e-9);
    }

    @Test
    void biomesHaveColours() {
        assertEquals(0x8DB360, BiomeColors.of("plains"));
        assertTrue(BiomeColors.has("deep_dark"));
        assertEquals(BiomeColors.UNKNOWN, BiomeColors.of("not_a_biome"));
        assertFalse(BiomeColors.has("not_a_biome"));
    }
}
