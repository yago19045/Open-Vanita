package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;

import java.util.HashSet;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Only the chosen blocks are built into the chunk meshes; every other block is left out, and the faces of the chosen
 * ones that touch a left out block are drawn. The hooks live in MixinSectionCompiler, MixinModelBlockRenderer and
 * MixinFluidRenderer; they ask {@link #hides}. Chunks are compiled off the main thread, so they read an immutable
 * snapshot of the list.
 */
@AutoService(Module.class)
public class XRay extends Module {
    public static XRay INSTANCE;

    private static final Set<String> DEFAULT_BLOCKS = Set.of(
            "minecraft:ancient_debris",
            "minecraft:chest",
            "minecraft:coal_ore", "minecraft:deepslate_coal_ore",
            "minecraft:copper_ore", "minecraft:deepslate_copper_ore",
            "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore",
            "minecraft:emerald_ore", "minecraft:deepslate_emerald_ore",
            "minecraft:gold_ore", "minecraft:deepslate_gold_ore",
            "minecraft:iron_ore", "minecraft:deepslate_iron_ore",
            "minecraft:lapis_ore", "minecraft:deepslate_lapis_ore",
            "minecraft:nether_gold_ore", "minecraft:nether_quartz_ore",
            "minecraft:redstone_ore", "minecraft:deepslate_redstone_ore",
            "minecraft:spawner");

    public final RegistryListSetting blocks = register(new RegistryListSetting("Blocks", "The blocks that stay visible",
            null, RegistryListSetting.Registry.BLOCKS, DEFAULT_BLOCKS));
    public final BooleanSetting fullBright = bool("FullBright", "Full brightness while XRay is on, so ores in dark caves can be seen", true);

    /** The visible blocks, rebuilt whenever the list changes. */
    private static volatile Set<Block> visible = Set.of();

    public XRay() {
        super("XRay", "Hides every block except the chosen ones", Category.RENDER);
        INSTANCE = this;
        blocks.onChange(value -> {
            rebuild();
            if (isEnabled()) reloadChunks();
        });
        rebuild();
    }

    @Override
    public void onEnable() {
        rebuild();
        reloadChunks();
    }

    @Override
    public void onDisable() {
        reloadChunks();
    }

    private void rebuild() {
        Set<Block> next = new HashSet<>();
        for (String id : blocks.get()) {
            Identifier key = Identifier.tryParse(id);
            if (key != null) BuiltInRegistries.BLOCK.getOptional(key).ifPresent(next::add);
        }
        visible = Set.copyOf(next);
    }

    /** As F3+A: the chunks are built again with or without the hidden blocks. */
    private static void reloadChunks() {
        if (MC.level != null) MC.levelExtractor.allChanged();
    }

    public static boolean active() {
        XRay module = INSTANCE;
        return module != null && module.isEnabled();
    }

    /** True when XRay is on and the block is not one of the visible ones. */
    public static boolean hides(BlockState state) {
        return active() && !state.isAir() && !visible.contains(state.getBlock());
    }

    /** MixinLightmapRenderStateExtractor: full Gamma brightness while XRay is on in a world. */
    public static boolean fullBright() {
        return active() && INSTANCE.fullBright.get() && MC.level != null;
    }
}
