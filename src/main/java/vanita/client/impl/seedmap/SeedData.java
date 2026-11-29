package vanita.client.impl.seedmap;

import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.Util;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * The vanilla datapack inside the game jar, loaded the way a server loads it: biomes, noise, structures, structure
 * sets, template pools and real tags. Loaded once (about a second), shared by every seed. The game's own registries
 * are not touched: the tags are bound only into these lookups.
 */
public final class SeedData {

    public final RegistryAccess.Frozen registries;
    /** Jigsaw structure pieces; null when they could not load (jigsaw structures then fall back to a biome check). */
    public final StructureTemplateManager templates;

    private SeedData(RegistryAccess.Frozen registries, StructureTemplateManager templates) {
        this.registries = registries;
        this.templates = templates;
    }

    /** Off the render thread only. {@code templateDir} holds the template storage's lock file. */
    public static SeedData load(Path templateDir) {
        MultiPackResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.<PackResources>of(ServerPacksSource.createVanillaPackSource().fullResources()));
        LayeredRegistryAccess<RegistryLayer> layered = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> pending = TagLoader.loadTagsForExistingRegistries(resources, layered.getLayer(RegistryLayer.STATIC));
        RegistryAccess.Frozen registries = RegistryDataLoader.load(resources,
                TagLoader.buildUpdatedLookups(layered.getAccessForLoading(RegistryLayer.WORLD), pending),
                RegistryDataLoader.WORLD_REGISTRIES, Util.backgroundExecutor()).join();
        StructureTemplateManager templates = null;
        try {
            LevelStorageSource.LevelStorageAccess storage = LevelStorageSource.createDefault(templateDir).createAccess("templates");
            templates = new StructureTemplateManager(resources, storage, DataFixers.getDataFixer(), BuiltInRegistries.BLOCK);
        } catch (IOException | RuntimeException e) {
            Log.warn("SeedMap: structure templates unavailable ({}), jigsaw structures are approximate", e.toString());
        }
        return new SeedData(registries, templates);
    }
}
