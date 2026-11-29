package vanita.client.impl.setting.settings;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.level.block.Block;

import java.util.function.BooleanSupplier;

/**
 * A list of blocks, items or potions picked in the ClickGUI's picker screen, saved as registry ids ("minecraft:stone").
 * Ids of blocks or items that no longer exist are kept, so a config survives a version change.
 */
public class RegistryListSetting extends SetSetting<String> {

    public enum Registry {
        BLOCKS("blocks"),
        ITEMS("items"),
        POTIONS("potions");

        private final String label;

        Registry(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private final Registry registry;

    public RegistryListSetting(String name, String description, BooleanSupplier visibility, Registry registry) {
        this(name, description, visibility, registry, java.util.Set.of());
    }

    /** With {@code defaults}: the registry ids it starts with. */
    public RegistryListSetting(String name, String description, BooleanSupplier visibility, Registry registry, java.util.Set<String> defaults) {
        super(name, description, visibility, String.class, defaults);
        this.registry = registry;
    }

    public Registry getRegistry() {
        return registry;
    }

    public boolean contains(Block block) {
        return contains(BuiltInRegistries.BLOCK.getKey(block).toString());
    }

    public boolean contains(Item item) {
        return contains(BuiltInRegistries.ITEM.getKey(item).toString());
    }

    public boolean contains(Holder<Potion> potion) {
        return potion.unwrapKey().map(key -> contains(key.identifier().toString())).orElse(false);
    }
}
