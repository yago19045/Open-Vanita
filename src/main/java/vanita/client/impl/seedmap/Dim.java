package vanita.client.impl.seedmap;

/** The three dimensions the map draws, with their vanilla build height. */
public enum Dim {
    OVERWORLD("Overworld", -64, 384),
    NETHER("Nether", 0, 256),
    END("End", 0, 256);

    public final String label;
    public final int minY;
    public final int height;

    Dim(String label, int minY, int height) {
        this.label = label;
        this.minY = minY;
        this.height = height;
    }
}
