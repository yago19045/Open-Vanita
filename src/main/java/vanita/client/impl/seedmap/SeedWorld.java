package vanita.client.impl.seedmap;

import java.util.concurrent.atomic.AtomicReferenceArray;

/** The dimensions of one seed, each built the first time it is asked for. */
public final class SeedWorld {

    private final SeedData data;
    private final long seed;
    /** Written only once a dimension is fully built, so {@link #built} reads it without waiting. */
    private final AtomicReferenceArray<DimWorld> dims = new AtomicReferenceArray<>(Dim.values().length);
    /** One lock per dimension: building one never holds up another, nor {@link #built}. */
    private final Object[] locks = new Object[Dim.values().length];

    public SeedWorld(SeedData data, long seed) {
        this.data = data;
        this.seed = seed;
        for (int i = 0; i < locks.length; i++) locks[i] = new Object();
    }

    public long seed() {
        return seed;
    }

    /** Builds the dimension if needed (a few hundred ms, the strongholds included): never on the render thread. */
    public DimWorld dim(Dim dim) {
        int i = dim.ordinal();
        DimWorld done = dims.get(i);
        if (done != null) return done;
        synchronized (locks[i]) {
            done = dims.get(i);
            if (done == null) {
                done = new DimWorld(data, seed, dim);
                dims.set(i, done);
            }
            return done;
        }
    }

    /** The dimension if it is built already, else null. Never blocks: safe on the render thread. */
    public DimWorld built(Dim dim) {
        return dims.get(dim.ordinal());
    }
}
