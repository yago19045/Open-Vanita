package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.modules.Module;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import vanita.client.impl.setting.settings.BooleanSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Switches off distracting screen effects. The hooks live in the mixins; they ask {@link #hides}. */
@AutoService(Module.class)
public class NoRender extends Module {
    public static NoRender INSTANCE;

    public final BooleanSetting hurtCam = bool("HurtCam", "No camera shake when taking damage", true);
    public final BooleanSetting fire = bool("Fire", "No fire overlay while burning", true);
    public final BooleanSetting water = bool("Water", "No underwater overlay", false);
    public final BooleanSetting inWall = bool("InWall", "No block texture when the camera is inside a block", true);
    public final BooleanSetting totem = bool("Totem", "No totem pop animation", false);
    public final BooleanSetting weather = bool("Weather", "No rain or snow", false);
    public final BooleanSetting fog = bool("Fog", "No fog, including distance, water, lava and blindness fog", false);
    public final BooleanSetting armor = bool("Armor", "No armor on players", false);
    public final BooleanSetting blockEntities = bool("BlockEntity", "No chests, signs, banners, beds and other block entities", false);
    public final BooleanSetting potions = bool("Potions", "No effect particles around entities", true);
    public final BooleanSetting explosions = bool("Explosions", "No explosion particles", true);
    public final BooleanSetting vignette = bool("Vignette", "No darkened screen edges", false);
    public final BooleanSetting pumpkin = bool("Pumpkin", "No carved pumpkin overlay", true);
    public final BooleanSetting portal = bool("Portal", "No nether portal overlay", true);
    public final BooleanSetting nausea = bool("Nausea", "No nausea overlay", true);
    public final BooleanSetting itemNames = bool("ItemNames", "No name tags or holograms servers put over dropped items", false);
    /** Vanilla turns and picks the model of grass, stone, sand and the like by a seed of the block's position, which a screenshot gives away. */
    public final BooleanSetting textureRotations = bool("TextureRotations", "Every block faces the same way, so no screenshot can leak your coordinates through texture rotations", false)
            .onChange(value -> reloadChunks());

    public NoRender() {
        super("NoRender", "Hides distracting screen effects", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        if (textureRotations.get()) reloadChunks();
    }

    @Override
    public void onDisable() {
        if (textureRotations.get()) reloadChunks();
    }

    /** As F3+A: the chunks are built again, so already built ones change their textures too. */
    private static void reloadChunks() {
        if (MC.level != null) MC.levelExtractor.allChanged();
    }

    /** MixinBlockStateBase: the position seed is the same for every block while TextureRotations is on. */
    public static boolean fixedSeed() {
        return hides(m -> m.textureRotations);
    }

    /**
     * ItemNames: a server's label on a dropped item, either the item's own name or a hologram (a text display, or an
     * invisible or marker armor stand) riding it or floating right over it.
     */
    public static boolean hidesItemLabel(Entity entity) {
        if (!hides(m -> m.itemNames)) return false;
        if (entity instanceof ItemEntity) return true;
        boolean hologram = entity instanceof Display.TextDisplay
                || entity instanceof ArmorStand stand && (stand.isInvisible() || stand.isMarker());
        if (!hologram) return false;
        if (entity.getVehicle() instanceof ItemEntity) return true;
        return !entity.level().getEntitiesOfClass(ItemEntity.class, entity.getBoundingBox().inflate(0.75, 2.0, 0.75)).isEmpty();
    }

    /** True when the module is on and the given effect is switched off. */
    public static boolean hides(java.util.function.Function<NoRender, BooleanSetting> effect) {
        NoRender module = INSTANCE;
        return module != null && module.isEnabled() && effect.apply(module).get();
    }
}
