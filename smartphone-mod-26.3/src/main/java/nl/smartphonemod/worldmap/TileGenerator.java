package nl.smartphonemod.worldmap;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes a biome tile with the server's own world generator, without loading or generating chunks: for every pixel
 * one biome lookup at the surface. The surface height is estimated every 8 pixels (on a grid) and interpolated, so
 * cave biomes under the ground don't show (like Chunkbase's "surface" view). Nether and End use a fixed height.
 * Runs on the world-map worker threads; Minecraft's own world generation uses these classes from many threads too.
 */
public final class TileGenerator {
    private TileGenerator() {}

    public static Tile generate(ServerLevel level, int zoom, int tx, int tz) {
        return generate(level, zoom, tx, tz, true);
    }

    /** {@code withHeights} false: fixed height (only for measuring what the surface estimate costs). */
    public static Tile generate(ServerLevel level, int zoom, int tx, int tz, boolean withHeights) {
        var generator = level.getChunkSource().getGenerator();
        RandomState random = level.getChunkSource().randomState();
        NoiseBiomeResolver resolver = generator.getBiomeSource().createCachingResolver(random);
        int bpp = Tile.blocksPerPixel(zoom), span = Tile.span(zoom);
        int x0 = tx * span, z0 = tz * span;
        int minY = level.getMinY(), maxY = level.getMaxY();

        boolean fixed = !withHeights || level.dimensionType().hasCeiling() || level.dimension() == Level.END;
        int fixedY = level.dimension() == Level.END ? 64 : (level.dimensionType().hasCeiling() ? 64 : generator.getSeaLevel() + 8);

        // Surface height on a 9×9 grid (every 8 pixels), then bilinear in between. A height lookup costs about as much
        // as 15 biome lookups, so this is where most of a tile's time goes; 8 pixels is a good balance.
        int step = 8, grid = Tile.SIZE / step + 1;
        int[] heights = new int[grid * grid];
        for (int gz = 0; gz < grid; gz++) {
            for (int gx = 0; gx < grid; gx++) {
                int h = fixedY;
                if (!fixed) {
                    int bx = x0 + gx * step * bpp, bz = z0 + gz * step * bpp;
                    try {
                        h = generator.getFirstFreeHeight(bx, bz, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                    } catch (RuntimeException e) {
                        h = fixedY;
                    }
                }
                heights[gz * grid + gx] = h;
            }
        }

        Map<Holder<Biome>, Integer> index = new IdentityHashMap<>();
        List<String> palette = new ArrayList<>();
        byte[] pixels = new byte[Tile.PIXELS];
        for (int pz = 0; pz < Tile.SIZE; pz++) {
            int gz = pz / step;
            float fz = (pz % step) / (float) step;
            for (int px = 0; px < Tile.SIZE; px++) {
                int gx = px / step;
                float fx = (px % step) / (float) step;
                int y;
                if (fixed) {
                    y = fixedY;
                } else {
                    float a = heights[gz * grid + gx], b = heights[gz * grid + gx + 1];
                    float c = heights[(gz + 1) * grid + gx], d = heights[(gz + 1) * grid + gx + 1];
                    y = Math.round((a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz) - 1;
                }
                y = Math.max(minY, Math.min(maxY, y));
                int bx = x0 + px * bpp + bpp / 2, bz = z0 + pz * bpp + bpp / 2;
                Holder<Biome> biome = resolver.getNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(y), QuartPos.fromBlock(bz));
                Integer i = index.get(biome);
                if (i == null) {
                    if (palette.size() >= Tile.UNKNOWN - 1) { // absurd number of biomes in one tile: reuse the last one
                        i = palette.size() - 1;
                    } else {
                        i = palette.size();
                        palette.add(biome.unwrapKey().map(k -> k.identifier().toString()).orElse("minecraft:plains"));
                    }
                    index.put(biome, i);
                }
                pixels[pz * Tile.SIZE + px] = (byte) (int) i;
            }
        }
        return new Tile(palette, pixels);
    }
}
