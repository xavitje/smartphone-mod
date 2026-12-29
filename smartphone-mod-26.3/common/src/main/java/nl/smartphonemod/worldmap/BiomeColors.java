package nl.smartphonemod.worldmap;

import java.util.HashMap;
import java.util.Map;

/**
 * Colours for the world map: one per vanilla biome, in an easy-to-read style (water blue, desert sand, snow white,
 * forests green, ...). Biomes from other mods get a fixed colour derived from their id, so every server shows them the
 * same way.
 */
public final class BiomeColors {
    private BiomeColors() {}

    private static final Map<String, Integer> COLORS = new HashMap<>();

    private static void c(int rgb, String... ids) {
        for (String id : ids) COLORS.put("minecraft:" + id, 0xFF000000 | rgb);
    }

    static {
        // water
        c(0x2E5FC4, "ocean");
        c(0x22479A, "deep_ocean");
        c(0x2B8FD0, "lukewarm_ocean");
        c(0x2277AE, "deep_lukewarm_ocean");
        c(0x22A8C9, "warm_ocean");
        c(0x3A5BA8, "cold_ocean");
        c(0x2D4787, "deep_cold_ocean");
        c(0x8EA8D8, "frozen_ocean");
        c(0x6E86BC, "deep_frozen_ocean");
        c(0x4A7FE0, "river");
        c(0xB4C8F0, "frozen_river");
        // coasts
        c(0xF0DEA0, "beach");
        c(0xF2F2E8, "snowy_beach");
        c(0x8E9196, "stony_shore");
        // plains & dry
        c(0x8DB360, "plains");
        c(0xA8C76A, "sunflower_plains");
        c(0xF4F7FA, "snowy_plains");
        c(0xC6E2F2, "ice_spikes");
        c(0xEED690, "desert");
        c(0xBDB25F, "savanna");
        c(0xA79D5A, "savanna_plateau");
        c(0x9A9A4E, "windswept_savanna");
        c(0xD97A3C, "badlands");
        c(0xE2894A, "eroded_badlands");
        c(0xB06A3B, "wooded_badlands");
        // forests
        c(0x3E8A3A, "forest");
        c(0x5FA055, "flower_forest");
        c(0x5C9D4D, "birch_forest");
        c(0x4E8E46, "old_growth_birch_forest");
        c(0x4C9A4A, "dappled_forest");
        c(0x2A5E26, "dark_forest");
        c(0xB8BDB0, "pale_garden");
        c(0x3F6E4C, "taiga");
        c(0xD7E3DD, "snowy_taiga");
        c(0x4B6A47, "old_growth_pine_taiga");
        c(0x466A50, "old_growth_spruce_taiga");
        c(0x2C8A1E, "jungle");
        c(0x4B9B32, "sparse_jungle");
        c(0x6AAA2C, "bamboo_jungle");
        c(0x4E7A3A, "swamp");
        c(0x3E6B4A, "mangrove_swamp");
        c(0xEBB5C9, "cherry_grove");
        c(0x9BC779, "meadow");
        // mountains
        c(0x7E8A7A, "windswept_hills");
        c(0x8A8F8C, "windswept_gravelly_hills");
        c(0x5D7A5A, "windswept_forest");
        c(0xD8E6EC, "grove");
        c(0xE9EFF3, "snowy_slopes");
        c(0xD0E2F2, "frozen_peaks");
        c(0xE6EEF4, "jagged_peaks");
        c(0x9EA2A4, "stony_peaks");
        // special
        c(0xA67AB8, "mushroom_fields");
        c(0x7D6A5A, "dripstone_caves");
        c(0x5A9E47, "lush_caves");
        c(0x1F2B33, "deep_dark");
        c(0xB7A23A, "sulfur_caves");
        // nether
        c(0x8A2F27, "nether_wastes");
        c(0x2B8A86, "warped_forest");
        c(0xA6222E, "crimson_forest");
        c(0x6E5544, "soul_sand_valley");
        c(0x4F4A4E, "basalt_deltas");
        // end
        c(0xD9D69A, "the_end");
        c(0xC8C48A, "end_highlands");
        c(0xBEB980, "end_midlands");
        c(0x9A976C, "small_end_islands");
        c(0x8E8C6A, "end_barrens");
        c(0x101014, "the_void");
    }

    /** Colour for a biome id ("minecraft:plains", "terralith:...", ...). */
    public static int color(String id) {
        Integer c = COLORS.get(id);
        if (c != null) return c;
        // stable colour from the id: medium saturation and lightness so it reads on the map
        int h = id.hashCode();
        float hue = ((h >>> 8) & 0xFFFF) / 65536f, sat = 0.35f + ((h & 0xFF) / 255f) * 0.25f, val = 0.55f + (((h >>> 24) & 0xFF) / 255f) * 0.3f;
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF);
    }
}
