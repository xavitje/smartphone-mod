package nl.smartphonemod.worldmap;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where structures can be, from Minecraft's own placement rules (like Chunkbase): for every structure set the candidate
 * chunk per region, its frequency and exclusion rules, and then the biome check that also decides which variant (a
 * plains or a desert village) it becomes. Such a spot is "possible": the game may still drop it on bad terrain.
 * Sets that place something in almost every chunk (mineshafts, buried treasure, nether fossils) are skipped.
 */
public final class StructureFinder {
    private StructureFinder() {}

    /** A possible structure: its id and chunk. */
    public record Candidate(String type, String set, int chunkX, int chunkZ) {}

    /** Per dimension, set and region: the result (null entry = nothing there). */
    private static final Map<String, Candidate> CACHE = new ConcurrentHashMap<>();
    private static final Candidate NONE = new Candidate("", "", 0, 0);

    public static void clearCache() {
        CACHE.clear();
    }

    /** All possible structures with their start chunk inside the block box [x0,x1]×[z0,z1]. */
    public static List<Candidate> find(ServerLevel level, int x0, int z0, int x1, int z1) {
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        long seed = state.getLevelSeed();
        int cx0 = x0 >> 4, cz0 = z0 >> 4, cx1 = x1 >> 4, cz1 = z1 >> 4;
        String dim = level.dimension().identifier().toString();
        NoiseBiomeResolver resolver = null;
        List<Candidate> out = new ArrayList<>();
        if (CACHE.size() > 200_000) CACHE.clear();
        for (Holder<StructureSet> setHolder : state.possibleStructureSets()) {
            StructureSet set = setHolder.value();
            String setId = setHolder.unwrapKey().map(k -> k.identifier().toString()).orElse("?");
            StructurePlacement placement = set.placement();
            if (placement instanceof RandomSpreadStructurePlacement rs) {
                int spacing = rs.spacing();
                if (spacing <= 2) continue;
                for (int gz = Math.floorDiv(cz0, spacing); gz <= Math.floorDiv(cz1, spacing); gz++) {
                    for (int gx = Math.floorDiv(cx0, spacing); gx <= Math.floorDiv(cx1, spacing); gx++) {
                        String key = dim + "|" + setId + "|" + gx + "|" + gz;
                        Candidate c = CACHE.get(key);
                        if (c == null) {
                            c = NONE;
                            ChunkPos cp = rs.getPotentialStructureChunk(seed, gx * spacing, gz * spacing);
                            if (rs.isStructureChunk(state, cp.x(), cp.z())) {
                                if (resolver == null) resolver = level.getChunkSource().getGenerator().getBiomeSource()
                                        .createCachingResolver(level.getChunkSource().randomState());
                                String type = pickVariant(level, resolver, set, seed, cp);
                                if (type != null) c = new Candidate(type, setId, cp.x(), cp.z());
                            }
                            CACHE.put(key, c);
                        }
                        if (c != NONE && c.chunkX() >= cx0 && c.chunkX() <= cx1 && c.chunkZ() >= cz0 && c.chunkZ() <= cz1) out.add(c);
                    }
                }
            } else if (placement instanceof ConcentricRingsStructurePlacement rings) {
                List<ChunkPos> positions = state.getRingPositionsFor(rings);
                if (positions == null) continue;
                String type = set.structures().isEmpty() ? null
                        : set.structures().get(0).structure().unwrapKey().map(k -> k.identifier().toString()).orElse(null);
                if (type == null) continue;
                for (ChunkPos cp : positions) {
                    if (cp.x() >= cx0 && cp.x() <= cx1 && cp.z() >= cz0 && cp.z() <= cz1) out.add(new Candidate(type, setId, cp.x(), cp.z()));
                }
            }
        }
        return out;
    }

    /**
     * Which structure of the set this chunk becomes, the way the game picks it: weighted at random (with the same
     * random seed as the game), and if the biome doesn't fit, the next one, until one fits. Null = none fits.
     */
    private static String pickVariant(ServerLevel level, NoiseBiomeResolver resolver, StructureSet set, long seed, ChunkPos cp) {
        List<StructureSet.StructureSelectionEntry> options = new ArrayList<>(set.structures());
        if (options.isEmpty()) return null;
        int bx = cp.getMinBlockX() + 8, bz = cp.getMinBlockZ() + 8;
        Integer surface = null;
        if (options.size() == 1) {
            return fits(level, resolver, options.get(0).structure(), bx, bz, surface) ? id(options.get(0).structure()) : null;
        }
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureSeed(seed, cp.x(), cp.z());
        int total = 0;
        for (var o : options) total += o.weight();
        while (!options.isEmpty() && total > 0) {
            int choice = random.nextInt(total), index = 0;
            for (var o : options) {
                choice -= o.weight();
                if (choice < 0) break;
                index++;
            }
            var selected = options.get(index);
            if (fits(level, resolver, selected.structure(), bx, bz, surface)) return id(selected.structure());
            options.remove(index);
            total -= selected.weight();
        }
        return null;
    }

    private static String id(Holder<Structure> s) {
        return s.unwrapKey().map(k -> k.identifier().toString()).orElse("?");
    }

    /** The biome check at the structure's height: underground ones deep down, the rest at the surface. */
    private static boolean fits(ServerLevel level, NoiseBiomeResolver resolver, Holder<Structure> structure, int bx, int bz, Integer surface) {
        String id = id(structure);
        int y;
        if (id.endsWith("ancient_city")) y = -27;
        else if (id.endsWith("trial_chambers")) y = -30;
        else if (level.dimensionType().hasCeiling() || level.dimension() == Level.END) y = 64;
        else {
            try {
                y = level.getChunkSource().getGenerator().getFirstFreeHeight(bx, bz, Heightmap.Types.WORLD_SURFACE_WG, level,
                        level.getChunkSource().randomState()) - 1;
            } catch (RuntimeException e) {
                y = level.getSeaLevel();
            }
        }
        var biome = resolver.getNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(y), QuartPos.fromBlock(bz));
        return structure.value().biomes().contains(biome);
    }

    /** Whether a chunk is a candidate spot of this set (for marking spots that turned out empty when loaded). */
    public static boolean isCandidateChunk(ChunkGeneratorStructureState state, StructurePlacement placement, int cx, int cz) {
        if (!(placement instanceof RandomSpreadStructurePlacement rs) || rs.spacing() <= 2) return false;
        ChunkPos cp = rs.getPotentialStructureChunk(state.getLevelSeed(), cx, cz);
        return cp.x() == cx && cp.z() == cz && rs.isStructureChunk(state, cx, cz);
    }
}
