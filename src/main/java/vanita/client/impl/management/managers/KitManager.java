package vanita.client.impl.management.managers;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import vanita.client.EntryPoint;
import vanita.client.impl.management.kits.KitFile;
import vanita.client.impl.management.kits.KitList;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The kits of .kit and AutoRegear, kept in {@code <gameDir>/vanita/kits.json} and saved on every change. Client thread. */
public class KitManager {
    private final Path file = Minecraft.getInstance().gameDirectory.toPath()
            .resolve(EntryPoint.MOD_ID).resolve("kits.json");
    private KitList list = new KitList();

    public void load() {
        try {
            KitFile.Loaded loaded = KitFile.load(file);
            list = loaded.list();
            if (loaded.recovered()) Log.warn("kits.json was unreadable; moved to kits.json.broken and started empty");
        } catch (IOException e) {
            Log.error("Could not read kits.json, starting with no kits", e);
            list = new KitList();
        }
    }

    /** Saves the inventory as {@code name} and makes it the active kit; false when the name is blank. */
    public boolean save(String name, Inventory inventory) {
        return save(name, slots(inventory));
    }

    /** Saves {@code slots} (36 kit keys) as {@code name} and makes it the active kit; false when the name is blank. */
    public boolean save(String name, List<String> slots) {
        if (!list.put(name, slots)) return false;
        list.setActive(name);
        write();
        return true;
    }

    public Optional<List<String>> get(String name) {
        return list.get(name);
    }

    /** The kit keys of the inventory's 36 slots. */
    public static List<String> slots(Inventory inventory) {
        List<String> slots = new ArrayList<>(KitList.SLOTS);
        for (int i = 0; i < KitList.SLOTS; i++) slots.add(key(inventory.getItem(i)));
        return slots;
    }

    /** An item to show for a kit key: the item, with its potion; empty for "" or an item that no longer exists. */
    public static ItemStack icon(String key) {
        if (key.isEmpty()) return ItemStack.EMPTY;
        int hash = key.indexOf('#');
        Identifier id = Identifier.tryParse(hash < 0 ? key : key.substring(0, hash));
        if (id == null) return ItemStack.EMPTY;
        Optional<Holder.Reference<Item>> item = BuiltInRegistries.ITEM.get(id);
        if (item.isEmpty()) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item.get());
        if (hash >= 0) {
            Identifier potion = Identifier.tryParse(key.substring(hash + 1));
            if (potion != null) BuiltInRegistries.POTION.get(potion)
                    .ifPresent(p -> stack.set(DataComponents.POTION_CONTENTS, new PotionContents(p)));
        }
        return stack;
    }

    public boolean load(String name) {
        if (!list.setActive(name)) return false;
        write();
        return true;
    }

    public boolean rename(String from, String to) {
        if (!list.rename(from, to)) return false;
        write();
        return true;
    }

    public boolean delete(String name) {
        if (!list.remove(name)) return false;
        write();
        return true;
    }

    public Optional<String> find(String name) {
        return list.find(name);
    }

    public Optional<String> active() {
        return list.active();
    }

    public Optional<List<String>> activeSlots() {
        return list.activeSlots();
    }

    public List<String> names() {
        return list.names();
    }

    /**
     * What a kit slot asks for: the item's id, with the potion for potions and tipped arrows so a Strength potion is
     * not taken for a Turtle Master one; "" for an empty stack.
     */
    public static String key(ItemStack stack) {
        if (stack.isEmpty()) return "";
        String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null) {
            String id = potion.potion().flatMap(Holder::unwrapKey).map(k -> k.identifier().toString()).orElse(null);
            if (id != null) key += "#" + id;
        }
        return key;
    }

    private void write() {
        try {
            KitFile.save(file, list);
        } catch (IOException e) {
            Log.error("Could not save kits.json", e);
        }
    }
}
