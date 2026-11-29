package vanita.client.impl.seedmap;

import java.util.Map;

import static java.util.Map.entry;

/** Map colours of the vanilla 26.3 biomes, by id path (the amidst / chunkbase palette, roughly). */
public final class BiomeColors {

    public static final int UNKNOWN = 0x808080;

    private static final Map<String, Integer> COLORS = Map.ofEntries(
            entry("the_void", 0x000000),
            entry("plains", 0x8DB360),
            entry("sunflower_plains", 0xB5DB88),
            entry("snowy_plains", 0xFFFFFF),
            entry("ice_spikes", 0xB4DCDC),
            entry("desert", 0xFA9418),
            entry("swamp", 0x07F9B2),
            entry("mangrove_swamp", 0x2CCC8E),
            entry("forest", 0x056621),
            entry("dappled_forest", 0x4C8A3A),
            entry("flower_forest", 0x2D8E49),
            entry("birch_forest", 0x307444),
            entry("dark_forest", 0x40511A),
            entry("pale_garden", 0x8A9A8A),
            entry("old_growth_birch_forest", 0x589C6C),
            entry("old_growth_pine_taiga", 0x596651),
            entry("old_growth_spruce_taiga", 0x818E79),
            entry("taiga", 0x0B6659),
            entry("snowy_taiga", 0x31554A),
            entry("savanna", 0xBDB25F),
            entry("savanna_plateau", 0xA79D64),
            entry("windswept_hills", 0x606060),
            entry("windswept_gravelly_hills", 0x888888),
            entry("windswept_forest", 0x507050),
            entry("windswept_savanna", 0xE5DA87),
            entry("jungle", 0x537B09),
            entry("sparse_jungle", 0x628B17),
            entry("bamboo_jungle", 0x768E14),
            entry("badlands", 0xD94515),
            entry("eroded_badlands", 0xFF6D3D),
            entry("wooded_badlands", 0xB09765),
            entry("meadow", 0x60A445),
            entry("cherry_grove", 0xE8A6C8),
            entry("grove", 0x47875A),
            entry("snowy_slopes", 0xC4C4C4),
            entry("frozen_peaks", 0xA0A0FF),
            entry("jagged_peaks", 0xDCDCC8),
            entry("stony_peaks", 0x7B8F74),
            entry("river", 0x0000FF),
            entry("frozen_river", 0xA0A0FF),
            entry("beach", 0xFADE55),
            entry("snowy_beach", 0xFAF0C0),
            entry("stony_shore", 0xA2A284),
            entry("warm_ocean", 0x0000AC),
            entry("lukewarm_ocean", 0x000090),
            entry("deep_lukewarm_ocean", 0x000040),
            entry("ocean", 0x000070),
            entry("deep_ocean", 0x000030),
            entry("cold_ocean", 0x202070),
            entry("deep_cold_ocean", 0x202038),
            entry("frozen_ocean", 0x7070D6),
            entry("deep_frozen_ocean", 0x404090),
            entry("mushroom_fields", 0xFF00FF),
            entry("dripstone_caves", 0x4E3012),
            entry("sulfur_caves", 0xC9B23C),
            entry("lush_caves", 0x283C00),
            entry("deep_dark", 0x0E1213),
            entry("nether_wastes", 0x572526),
            entry("crimson_forest", 0xDD0808),
            entry("warped_forest", 0x49907B),
            entry("soul_sand_valley", 0x4D3A2E),
            entry("basalt_deltas", 0x403636),
            entry("the_end", 0x8080FF),
            entry("small_end_islands", 0x4B4BAB),
            entry("end_midlands", 0xC9C959),
            entry("end_highlands", 0xB5B536),
            entry("end_barrens", 0x7070CC));

    private BiomeColors() {
    }

    /** RGB of the biome, or {@link #UNKNOWN}. */
    public static int of(String path) {
        return COLORS.getOrDefault(path, UNKNOWN);
    }

    public static boolean has(String path) {
        return COLORS.containsKey(path);
    }
}
