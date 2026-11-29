package vanita.client.impl.management.waypoints;

import java.util.Locale;

/**
 * A marked place: {@code dimension} is "overworld", "nether" or "end"; {@code server} is the address it belongs to
 * (see {@link #serverKey}). Coordinates keep one decimal. Pure: no Minecraft.
 */
public record Waypoint(String name, double x, double y, double z, String dimension, String server, boolean visible) {

    public static final String SINGLEPLAYER = "singleplayer";

    public Waypoint {
        x = round(x);
        y = round(y);
        z = round(z);
    }

    public Waypoint(String name, double x, double y, double z, String dimension, String server) {
        this(name, x, y, z, dimension, server, true);
    }

    public Waypoint withName(String to) {
        return new Waypoint(to, x, y, z, dimension, server, visible);
    }

    public Waypoint withVisible(boolean to) {
        return new Waypoint(name, x, y, z, dimension, server, to);
    }

    public boolean is(String name, String server) {
        return this.name.equalsIgnoreCase(name) && this.server.equalsIgnoreCase(server);
    }

    /**
     * Where this waypoint is seen from {@code in}: x and z times 1/8 from the overworld into the nether and times 8
     * back, y kept; null when the dimensions are not linked (anything with the end).
     */
    public double[] at(String in) {
        if (dimension.equals(in)) return new double[]{x, y, z};
        if (dimension.equals("overworld") && in.equals("nether")) return new double[]{x / 8, y, z / 8};
        if (dimension.equals("nether") && in.equals("overworld")) return new double[]{x * 8, y, z * 8};
        return null;
    }

    /** The server address without the default port, lower-case; {@link #SINGLEPLAYER} with none. */
    public static String serverKey(String address) {
        if (address == null || address.isBlank()) return SINGLEPLAYER;
        String key = address.trim().toLowerCase(Locale.ROOT);
        return key.endsWith(":25565") ? key.substring(0, key.length() - ":25565".length()) : key;
    }

    private static double round(double value) {
        return Math.floor(value * 10) / 10;
    }
}
