package vanita.client.impl.seedmap;

import java.util.Random;

/** Where slimes spawn below y 40. */
public final class SlimeChunks {

    private SlimeChunks() {
    }

    /** Vanilla's {@code WorldgenRandom.seedSlimeChunk(cx, cz, seed, 987234911).nextInt(10) == 0}, int overflow included. */
    public static boolean isSlime(long seed, int cx, int cz) {
        long mixed = seed + (long) (cx * cx * 4987142) + (long) (cx * 5947611) + (long) (cz * cz) * 4392871L
                + (long) (cz * 389711) ^ 987234911L;
        return new Random(mixed).nextInt(10) == 0;
    }
}
