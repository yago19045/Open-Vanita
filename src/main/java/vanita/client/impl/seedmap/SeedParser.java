package vanita.client.impl.seedmap;

/** A typed seed read the way the game reads the world creation field. */
public final class SeedParser {

    private SeedParser() {
    }

    /** A number as it is, any other text as its hashCode; null when blank. */
    public static Long parse(String text) {
        if (text == null) return null;
        String s = text.trim();
        if (s.isEmpty()) return null;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return (long) s.hashCode();
        }
    }
}
