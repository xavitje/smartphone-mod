package nl.smartphonemod.worldmap;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Structure "families" for the world map (all villages are one family, all shipwrecks another, ...), with a colour and
 * a letter for the map icon. Used by server (player filters) and client (icons, filter list, names).
 */
public final class StructureTypes {
    private StructureTypes() {}

    public record Look(int color, String glyph) {}

    private static final Map<String, Look> LOOKS = new LinkedHashMap<>();

    static {
        LOOKS.put("village", new Look(0xFFC98A3D, "V"));
        LOOKS.put("pillager_outpost", new Look(0xFF5B5F66, "P"));
        LOOKS.put("mansion", new Look(0xFF6B4A2E, "M"));
        LOOKS.put("desert_pyramid", new Look(0xFFE2C46E, "D"));
        LOOKS.put("jungle_pyramid", new Look(0xFF3E8E3A, "J"));
        LOOKS.put("swamp_hut", new Look(0xFF6E5A8A, "H"));
        LOOKS.put("igloo", new Look(0xFFD8ECF5, "I"));
        LOOKS.put("monument", new Look(0xFF2BB5C9, "O"));
        LOOKS.put("ocean_ruin", new Look(0xFF2E8C8C, "R"));
        LOOKS.put("shipwreck", new Look(0xFF8A6A48, "S"));
        LOOKS.put("ruined_portal", new Look(0xFF9B59D0, "◇"));
        LOOKS.put("stronghold", new Look(0xFF2FA36B, "E"));
        LOOKS.put("ancient_city", new Look(0xFF1F3F5C, "A"));
        LOOKS.put("trial_chambers", new Look(0xFFD9822B, "T"));
        LOOKS.put("trail_ruins", new Look(0xFFB06A4E, "R"));
        LOOKS.put("fortress", new Look(0xFFB0302A, "F"));
        LOOKS.put("bastion_remnant", new Look(0xFF2A2A2E, "B"));
        LOOKS.put("end_city", new Look(0xFFB48CD9, "C"));
        LOOKS.put("abandoned_camp", new Look(0xFF7D8B4A, "K"));
    }

    /** Structures that are everywhere or underground and only clutter the map. */
    private static final java.util.Set<String> IGNORED = java.util.Set.of("mineshaft", "mineshaft_mesa", "buried_treasure",
            "nether_fossil", "desert_well");

    public static boolean ignored(String id) {
        return id.startsWith("minecraft:") && IGNORED.contains(id.substring(10));
    }

    /** "minecraft:village_plains" -> "village"; ids of other mods keep their full id as family. */
    public static String family(String id) {
        if (!id.startsWith("minecraft:")) return id;
        String p = id.substring(10);
        if (p.startsWith("village_")) return "village";
        if (p.startsWith("shipwreck")) return "shipwreck";
        if (p.startsWith("ocean_ruin")) return "ocean_ruin";
        if (p.startsWith("ruined_portal")) return "ruined_portal";
        if (p.startsWith("abandoned_camp")) return "abandoned_camp";
        return p;
    }

    public static Look look(String family) {
        Look l = LOOKS.get(family);
        if (l != null) return l;
        int h = family.hashCode();
        String letter = family.substring(family.indexOf(':') + 1, family.indexOf(':') + 2).toUpperCase(java.util.Locale.ROOT);
        return new Look(0xFF000000 | (java.awt.Color.HSBtoRGB(((h >>> 8) & 0xFFFF) / 65536f, 0.45f, 0.7f) & 0xFFFFFF), letter);
    }

    /** Families in a fixed, sensible order for the filter list. */
    public static java.util.List<String> knownFamilies() {
        return java.util.List.copyOf(LOOKS.keySet());
    }

    /** Whether players may see this structure, by the config list ("*", families or full ids). */
    public static boolean allowed(java.util.List<String> list, String id) {
        return list.contains("*") || list.contains(family(id)) || list.contains(id);
    }
}
