package vanita.client.impl.management.waypoints;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The waypoints of every server; a name is unique per server, without case. Pure: no Minecraft. */
public final class WaypointList {
    private final List<Waypoint> waypoints = new ArrayList<>();

    /** False for a blank name or one this server already has. */
    public boolean add(Waypoint waypoint) {
        if (waypoint.name() == null || waypoint.name().isBlank() || find(waypoint.name(), waypoint.server()).isPresent()) return false;
        return waypoints.add(waypoint);
    }

    public boolean remove(String name, String server) {
        return waypoints.removeIf(w -> w.is(name, server));
    }

    /** False when there is no such waypoint or the new name is blank or taken. */
    public boolean rename(String name, String server, String to) {
        Optional<Waypoint> found = find(name, server);
        if (found.isEmpty() || to == null || to.isBlank()) return false;
        if (!name.equalsIgnoreCase(to) && find(to, server).isPresent()) return false;
        waypoints.set(waypoints.indexOf(found.get()), found.get().withName(to));
        return true;
    }

    /** The new visibility, or empty when there is no such waypoint. */
    public Optional<Boolean> toggle(String name, String server) {
        Optional<Waypoint> found = find(name, server);
        if (found.isEmpty()) return Optional.empty();
        Waypoint flipped = found.get().withVisible(!found.get().visible());
        waypoints.set(waypoints.indexOf(found.get()), flipped);
        return Optional.of(flipped.visible());
    }

    public Optional<Waypoint> find(String name, String server) {
        return waypoints.stream().filter(w -> w.is(name, server)).findFirst();
    }

    /** An unmodifiable snapshot, in the order they were added. */
    public List<Waypoint> all() {
        return List.copyOf(waypoints);
    }

    public List<Waypoint> of(String server) {
        return waypoints.stream().filter(w -> w.server().equalsIgnoreCase(server)).toList();
    }

    /** "{@code base} N" with the lowest N from 1 that this server has not used. */
    public String nextName(String base, String server) {
        for (int n = 1; ; n++) {
            String name = base + " " + n;
            if (find(name, server).isEmpty()) return name;
        }
    }

    public JsonObject toJson() {
        JsonArray array = new JsonArray();
        for (Waypoint w : waypoints) {
            JsonObject o = new JsonObject();
            o.addProperty("name", w.name());
            o.addProperty("x", w.x());
            o.addProperty("y", w.y());
            o.addProperty("z", w.z());
            o.addProperty("dimension", w.dimension());
            o.addProperty("server", w.server());
            o.addProperty("visible", w.visible());
            array.add(o);
        }
        JsonObject root = new JsonObject();
        root.add("waypoints", array);
        return root;
    }

    /** Entries missing a field or of the wrong type are skipped; a missing or malformed list gives an empty one. */
    public static WaypointList fromJson(JsonObject root) {
        WaypointList list = new WaypointList();
        if (root == null || !(root.get("waypoints") instanceof JsonArray array)) return list;
        for (JsonElement element : array) {
            if (!(element instanceof JsonObject o)) continue;
            String name = string(o, "name");
            String dimension = string(o, "dimension");
            String server = string(o, "server");
            Double x = number(o, "x"), y = number(o, "y"), z = number(o, "z");
            if (name == null || dimension == null || server == null || x == null || y == null || z == null) continue;
            boolean visible = !(o.get("visible") instanceof JsonElement v && v.isJsonPrimitive()
                    && v.getAsJsonPrimitive().isBoolean() && !v.getAsBoolean());
            list.add(new Waypoint(name, x, y, z, dimension, server, visible));
        }
        return list;
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }

    private static Double number(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : null;
    }
}
