package vanita.client.impl.management.kits;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The saved kits and which one AutoRegear fills to. A kit is the item key of each of the 36 inventory slots (0-8 the
 * hotbar, 9-35 the main inventory), "" for a slot left empty. Names are unique without case. Pure: Gson only.
 */
public final class KitList {
    public static final int SLOTS = 36;

    private final Map<String, List<String>> kits = new LinkedHashMap<>();
    private String active;

    /** Saves {@code slots} as {@code name}, replacing a kit of that name; false when the name is blank. */
    public boolean put(String name, List<String> slots) {
        if (name == null || name.isBlank() || slots.size() != SLOTS) return false;
        String old = find(name).orElse(null);
        if (old != null) {
            kits.remove(old);
            if (old.equals(active)) active = name;
        }
        kits.put(name, List.copyOf(slots));
        return true;
    }

    /** The stored spelling of {@code name}. */
    public Optional<String> find(String name) {
        if (name == null) return Optional.empty();
        return kits.keySet().stream().filter(k -> k.equalsIgnoreCase(name)).findFirst();
    }

    public Optional<List<String>> get(String name) {
        return find(name).map(kits::get);
    }

    public boolean remove(String name) {
        Optional<String> found = find(name);
        if (found.isEmpty()) return false;
        kits.remove(found.get());
        if (found.get().equals(active)) active = null;
        return true;
    }

    /** False when there is no {@code from}, {@code to} is blank, or another kit already has {@code to}. */
    public boolean rename(String from, String to) {
        Optional<String> found = find(from);
        if (found.isEmpty() || to == null || to.isBlank()) return false;
        Optional<String> taken = find(to);
        if (taken.isPresent() && !taken.get().equals(found.get())) return false;
        // Keeps the kits' order: rebuild the map with the new name in place.
        Map<String, List<String>> copy = new LinkedHashMap<>(kits);
        kits.clear();
        copy.forEach((k, v) -> kits.put(k.equals(found.get()) ? to : k, v));
        if (found.get().equals(active)) active = to;
        return true;
    }

    public boolean setActive(String name) {
        Optional<String> found = find(name);
        found.ifPresent(k -> active = k);
        return found.isPresent();
    }

    public Optional<String> active() {
        return Optional.ofNullable(active);
    }

    public Optional<List<String>> activeSlots() {
        return active().map(kits::get);
    }

    public List<String> names() {
        return Collections.unmodifiableList(new ArrayList<>(kits.keySet()));
    }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        if (active != null) root.addProperty("active", active);
        JsonObject all = new JsonObject();
        kits.forEach((name, slots) -> {
            JsonArray array = new JsonArray();
            slots.forEach(array::add);
            all.add(name, array);
        });
        root.add("kits", all);
        return root;
    }

    /** Kits that are not 36 strings are skipped; an active name with no kit is dropped. */
    public static KitList fromJson(JsonObject root) {
        KitList list = new KitList();
        if (root.has("kits") && root.get("kits").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("kits").entrySet()) {
                if (!entry.getValue().isJsonArray()) continue;
                List<String> slots = new ArrayList<>();
                for (JsonElement slot : entry.getValue().getAsJsonArray()) {
                    if (!slot.isJsonPrimitive()) break;
                    slots.add(slot.getAsString().toLowerCase(Locale.ROOT));
                }
                list.put(entry.getKey(), slots);
            }
        }
        if (root.has("active") && root.get("active").isJsonPrimitive()) list.setActive(root.get("active").getAsString());
        return list;
    }
}
