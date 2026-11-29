package vanita.client.impl.seedmap;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What the map can show. {@link #maxZoom} is the farthest zoom (blocks per pixel) its icons still draw at. */
public enum StructureType {
    VILLAGE("Village", 32, Dim.OVERWORLD),
    OUTPOST("Pillager Outpost", 32, Dim.OVERWORLD),
    DESERT_PYRAMID("Desert Pyramid", 16, Dim.OVERWORLD),
    JUNGLE_TEMPLE("Jungle Temple", 16, Dim.OVERWORLD),
    SWAMP_HUT("Swamp Hut", 16, Dim.OVERWORLD),
    IGLOO("Igloo", 16, Dim.OVERWORLD),
    MONUMENT("Ocean Monument", 32, Dim.OVERWORLD),
    MANSION("Woodland Mansion", 256, Dim.OVERWORLD),
    OCEAN_RUINS("Ocean Ruins", 8, Dim.OVERWORLD),
    SHIPWRECK("Shipwreck", 8, Dim.OVERWORLD),
    BURIED_TREASURE("Buried Treasure", 2, Dim.OVERWORLD),
    RUINED_PORTAL("Ruined Portal", 8, Dim.OVERWORLD, Dim.NETHER),
    MINESHAFT("Mineshaft", 2, Dim.OVERWORLD),
    ANCIENT_CITY("Ancient City", 32, Dim.OVERWORLD),
    TRAIL_RUINS("Trail Ruins", 16, Dim.OVERWORLD),
    TRIAL_CHAMBERS("Trial Chambers", 32, Dim.OVERWORLD),
    STRONGHOLD("Stronghold", 256, Dim.OVERWORLD),
    SPAWN("World Spawn", 256, Dim.OVERWORLD),
    FORTRESS("Nether Fortress", 32, Dim.NETHER),
    BASTION("Bastion Remnant", 32, Dim.NETHER),
    END_CITY("End City", 32, Dim.END),
    END_GATEWAY("End Gateway", 256, Dim.END),
    EXIT_PORTAL("Exit Portal", 256, Dim.END);

    public final String label;
    public final int maxZoom;
    private final Dim[] dims;

    StructureType(String label, int maxZoom, Dim... dims) {
        this.label = label;
        this.maxZoom = maxZoom;
        this.dims = dims;
    }

    public boolean in(Dim dim) {
        for (Dim d : dims) if (d == dim) return true;
        return false;
    }

    /** The item drawn as the icon (a method, so tests can use the enum without the item registry). */
    public Item icon() {
        return switch (this) {
            case VILLAGE -> Items.BELL;
            case OUTPOST -> Items.CROSSBOW;
            case DESERT_PYRAMID -> Items.CHISELED_SANDSTONE;
            case JUNGLE_TEMPLE -> Items.MOSSY_COBBLESTONE;
            case SWAMP_HUT -> Items.CAULDRON;
            case IGLOO -> Items.SNOW_BLOCK;
            case MONUMENT -> Items.PRISMARINE;
            case MANSION -> Items.TOTEM_OF_UNDYING;
            case OCEAN_RUINS -> Items.SUSPICIOUS_SAND;
            case SHIPWRECK -> Items.OAK_BOAT;
            case BURIED_TREASURE -> Items.HEART_OF_THE_SEA;
            case RUINED_PORTAL -> Items.CRYING_OBSIDIAN;
            case MINESHAFT -> Items.RAIL;
            case ANCIENT_CITY -> Items.SCULK_SHRIEKER;
            case TRAIL_RUINS -> Items.BRUSH;
            case TRIAL_CHAMBERS -> Items.TRIAL_KEY;
            case STRONGHOLD -> Items.ENDER_EYE;
            case SPAWN -> Items.BED.red();
            case FORTRESS -> Items.NETHER_BRICKS;
            case BASTION -> Items.GILDED_BLACKSTONE;
            case END_CITY -> Items.PURPUR_BLOCK;
            case END_GATEWAY -> Items.ENDER_PEARL;
            case EXIT_PORTAL -> Items.DRAGON_EGG;
        };
    }

    /** The type of a vanilla structure from its id's path; null for ones the map leaves out (nether fossils). */
    public static StructureType of(String path) {
        if (path.startsWith("village_")) return VILLAGE;
        if (path.startsWith("ruined_portal")) return RUINED_PORTAL;
        if (path.startsWith("ocean_ruin")) return OCEAN_RUINS;
        if (path.startsWith("shipwreck")) return SHIPWRECK;
        if (path.startsWith("mineshaft")) return MINESHAFT;
        return switch (path) {
            case "pillager_outpost" -> OUTPOST;
            case "desert_pyramid" -> DESERT_PYRAMID;
            case "jungle_pyramid" -> JUNGLE_TEMPLE;
            case "swamp_hut" -> SWAMP_HUT;
            case "igloo" -> IGLOO;
            case "monument" -> MONUMENT;
            case "mansion" -> MANSION;
            case "buried_treasure" -> BURIED_TREASURE;
            case "ancient_city" -> ANCIENT_CITY;
            case "trail_ruins" -> TRAIL_RUINS;
            case "trial_chambers" -> TRIAL_CHAMBERS;
            case "stronghold" -> STRONGHOLD;
            case "fortress" -> FORTRESS;
            case "bastion_remnant" -> BASTION;
            case "end_city" -> END_CITY;
            default -> null;
        };
    }
}
