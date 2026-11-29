package vanita.client.impl.seedmap;

/** Coordinates typed in the "Go to" box. */
public final class Coords {

    private Coords() {
    }

    /** "x z" or "x y z" (spaces or commas) as {x, z} in whole blocks; null when it is not that. */
    public static int[] parse(String text) {
        if (text == null) return null;
        String[] parts = text.trim().replace(',', ' ').split("\\s+");
        if (parts.length != 2 && parts.length != 3) return null;
        try {
            int x = (int) Math.floor(Double.parseDouble(parts[0]));
            int z = (int) Math.floor(Double.parseDouble(parts[parts.length - 1]));
            return new int[]{x, z};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
