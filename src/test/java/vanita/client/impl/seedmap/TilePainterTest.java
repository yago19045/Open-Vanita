package vanita.client.impl.seedmap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TilePainterTest {

    private static final TilePainter.Layers PLAIN = new TilePainter.Layers(false, false);

    private static DimWorld overworld() {
        return new SeedWorld(TestSeeds.data(), TestSeeds.SEED).dim(Dim.OVERWORLD);
    }

    @Test
    void plainTilesAreBiomeColours() {
        DimWorld world = overworld();
        int[] pixels = TilePainter.paint(world, 3, 0, 0, PLAIN);
        assertEquals(MapView.TILE * MapView.TILE, pixels.length);
        for (int p : pixels) assertEquals(0xFF, p >>> 24);
        // Pixel (5, 9) at level 3 shows the block at the middle of its 8x8 square.
        int expected = 0xFF000000 | BiomeColors.of(DimWorld.path(world.biome(5 * 8 + 4, 9 * 8 + 4)));
        assertEquals(expected, pixels[9 * MapView.TILE + 5]);
    }

    @Test
    void paintingIsRepeatable() {
        assertArrayEquals(TilePainter.paint(overworld(), 4, -1, 2, new TilePainter.Layers(true, false)),
                TilePainter.paint(overworld(), 4, -1, 2, new TilePainter.Layers(true, false)));
    }

    @Test
    void reliefShadesTheOverworldOnly() {
        assertFalse(java.util.Arrays.equals(TilePainter.paint(overworld(), 4, 0, 0, PLAIN),
                TilePainter.paint(overworld(), 4, 0, 0, new TilePainter.Layers(true, false))));
        DimWorld nether = new SeedWorld(TestSeeds.data(), TestSeeds.SEED).dim(Dim.NETHER);
        assertArrayEquals(TilePainter.paint(nether, 4, 0, 0, PLAIN), TilePainter.paint(nether, 4, 0, 0, new TilePainter.Layers(true, false)));
    }

    @Test
    void slimeChunksShowOnlyClose() {
        DimWorld world = overworld();
        int[] plain = TilePainter.paint(world, 0, 0, 0, PLAIN);
        int[] slime = TilePainter.paint(world, 0, 0, 0, new TilePainter.Layers(false, true));
        int changed = 0;
        for (int j = 0; j < MapView.TILE; j++) {
            for (int i = 0; i < MapView.TILE; i++) {
                boolean isSlime = SlimeChunks.isSlime(TestSeeds.SEED, i >> 4, j >> 4);
                boolean differs = plain[j * MapView.TILE + i] != slime[j * MapView.TILE + i];
                if (differs) changed++;
                if (!isSlime) assertFalse(differs, "pixel " + i + "," + j);
            }
        }
        assertTrue(changed > 0, "some of the 64 chunks are slime chunks");
        assertArrayEquals(TilePainter.paint(world, 4, 0, 0, PLAIN), TilePainter.paint(world, 4, 0, 0, new TilePainter.Layers(false, true)));
    }

    @Test
    void closeTilesRepeatEachBiomeSample() {
        int[] pixels = TilePainter.paint(overworld(), 0, 0, 0, PLAIN);
        // Level 0 samples every 4 pixels: a 4x4 block of pixels shares one colour.
        for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) assertEquals(pixels[0], pixels[j * MapView.TILE + i]);
    }
}
