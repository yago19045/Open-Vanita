package vanita.client.impl.management.alts;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The accounts, in the order they were added. The JSON is written field by field so a rename in {@link Alt} never wipes
 * the list, and so the access token and xuid are never written. Pure: Gson only.
 */
public final class AltList {
    private final List<Alt> alts = new ArrayList<>();

    public List<Alt> all() {
        return Collections.unmodifiableList(alts);
    }

    /** False for an offline name already on the list (any case); nothing is added then. */
    public boolean add(Alt alt) {
        if (alt.getType() == Alt.Type.OFFLINE) {
            for (Alt other : alts) {
                if (other.getType() == Alt.Type.OFFLINE && other.getName().equalsIgnoreCase(alt.getName())) return false;
            }
        }
        alts.add(alt);
        return true;
    }

    /** Signing in again to the same Microsoft account replaces its entry, in place, instead of adding a second one. */
    public void upsert(Alt alt) {
        if (alt.getType() == Alt.Type.MICROSOFT && alt.getUuid() != null) {
            for (int i = 0; i < alts.size(); i++) {
                Alt other = alts.get(i);
                if (other.getType() == Alt.Type.MICROSOFT && alt.getUuid().equals(other.getUuid())) {
                    alts.set(i, alt);
                    return;
                }
            }
        }
        alts.add(alt);
    }

    public boolean remove(Alt alt) {
        return alts.remove(alt);
    }

    public JsonObject toJson() {
        JsonArray array = new JsonArray();
        for (Alt alt : alts) {
            JsonObject object = new JsonObject();
            object.addProperty("Type", alt.getType().name());
            object.addProperty("Name", alt.getName());
            if (alt.getUuid() != null) object.addProperty("UUID", alt.getUuid().toString());
            if (alt.getRefreshToken() != null) object.addProperty("RefreshToken", alt.getRefreshToken());
            array.add(object);
        }
        JsonObject root = new JsonObject();
        root.add("Alts", array);
        return root;
    }

    public static AltList fromJson(JsonObject root) {
        AltList list = new AltList();
        if (!root.has("Alts") || !root.get("Alts").isJsonArray()) return list;
        for (JsonElement element : root.getAsJsonArray("Alts")) {
            Alt alt = read(element);
            if (alt != null) list.alts.add(alt);
        }
        return list;
    }

    /** Null for an entry that cannot be an account: it is skipped and the others still load. */
    private static Alt read(JsonElement element) {
        if (!element.isJsonObject()) return null;
        JsonObject object = element.getAsJsonObject();
        String typeName = string(object, "Type");
        String name = string(object, "Name");
        if (typeName == null || name == null) return null;

        Alt.Type type;
        try {
            type = Alt.Type.valueOf(typeName);
        } catch (IllegalArgumentException e) {
            return null;
        }
        UUID uuid = parseUuid(string(object, "UUID"));

        if (type == Alt.Type.OFFLINE) {
            Alt alt = Alt.offline(name);
            if (uuid != null) alt.setUuid(uuid);
            return alt;
        }
        Alt alt = new Alt(Alt.Type.MICROSOFT, name, uuid);
        alt.setRefreshToken(string(object, "RefreshToken"));
        return alt;
    }

    /** The field if it is a JSON string, else null (missing, null, number, array, object...). */
    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return null;
        return value.getAsString();
    }

    private static UUID parseUuid(String text) {
        if (text == null) return null;
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
