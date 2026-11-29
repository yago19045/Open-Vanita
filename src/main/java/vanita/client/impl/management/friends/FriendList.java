package vanita.client.impl.management.friends;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Friend names, compared without case; each keeps the spelling of its first add. Pure: no Minecraft. */
public final class FriendList {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    /** Lower-case key to the spelling it was added with, in insertion order. */
    private final Map<String, String> names = new LinkedHashMap<>();

    public static boolean isValidName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    /** False for an invalid name or one already in the list. */
    public boolean add(String name) {
        if (!isValidName(name)) return false;
        return names.putIfAbsent(key(name), name) == null;
    }

    public boolean remove(String name) {
        return name != null && names.remove(key(name)) != null;
    }

    public boolean contains(String name) {
        return name != null && names.containsKey(key(name));
    }

    /** An unmodifiable snapshot, in the order the names were added. */
    public List<String> names() {
        return List.copyOf(names.values());
    }

    public JsonObject toJson() {
        JsonArray array = new JsonArray();
        for (String name : names.values()) array.add(name);
        JsonObject root = new JsonObject();
        root.add("friends", array);
        return root;
    }

    /** Anything that is not a valid name string is skipped; a missing or malformed list gives an empty one. */
    public static FriendList fromJson(JsonObject root) {
        FriendList list = new FriendList();
        if (root == null || !(root.get("friends") instanceof JsonArray array)) return list;
        for (JsonElement element : array) {
            // A number would pass getAsString, so only real strings count.
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                list.add(element.getAsString());
            }
        }
        return list;
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
