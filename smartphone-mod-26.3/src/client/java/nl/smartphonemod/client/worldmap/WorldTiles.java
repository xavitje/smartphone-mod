package nl.smartphonemod.client.worldmap;

import com.mojang.blaze3d.platform.NativeImage;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import nl.smartphonemod.worldmap.BiomeColors;
import nl.smartphonemod.worldmap.Tile;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client side of the world map: the tiles the server sent (as small textures, kept for the session so reopening the
 * map is instant), what is still on its way, and the map info (range, admin).
 */
public final class WorldTiles {
    public static final class Entry {
        public final Identifier texture;
        public final List<String> palette;
        public final byte[] pixels;
        public final boolean masked;
        final double fetchX, fetchZ;
        final DynamicTexture dynamic;
        /** Overlay that darkens everything except one biome (made when first needed). */
        Identifier hlTexture;
        DynamicTexture hlDynamic;
        String hlBiome;

        Entry(Identifier texture, DynamicTexture dynamic, List<String> palette, byte[] pixels, boolean masked, double fx, double fz) {
            this.texture = texture;
            this.dynamic = dynamic;
            this.palette = palette;
            this.pixels = pixels;
            this.masked = masked;
            this.fetchX = fx;
            this.fetchZ = fz;
        }

        /** Biome id at a pixel, or null when not visible. */
        public String biome(int px, int pz) {
            int i = pixels[pz * Tile.SIZE + px] & 0xFF;
            return i == Tile.UNKNOWN || i >= palette.size() ? null : palette.get(i);
        }
    }

    private static final int MAX_TILES = 320, MAX_PENDING = 48;
    private static final LinkedHashMap<String, Entry> TILES = new LinkedHashMap<>(64, 0.75f, true);
    private static final Map<String, Long> PENDING = new HashMap<>();
    private static long lastSend;
    private static int counter;

    public static S2C.WorldMapInfo info;
    public static long infoAskedAt;

    private WorldTiles() {}

    static String key(String dim, int zoom, int x, int z) {
        return dim + "/" + zoom + "/" + x + "/" + z;
    }

    public static Entry get(String dim, int zoom, int x, int z) {
        return TILES.get(key(dim, zoom, x, z));
    }

    /** Asks for the server's map info (once per opening). */
    public static void open() {
        infoAskedAt = System.currentTimeMillis();
        if (ClientPlayNetworking.canSend(C2S.WorldMapOpen.ID)) ClientPlayNetworking.send(C2S.WorldMapOpen.INSTANCE);
    }

    /** The map was closed: the server can drop what we still asked for. */
    public static void close(String dim) {
        PENDING.clear();
        if (dim != null && ClientPlayNetworking.canSend(C2S.WorldMapTiles.ID)) ClientPlayNetworking.send(new C2S.WorldMapTiles(dim, 0, List.of()));
    }

    /**
     * Requests the tiles in {@code wanted} (nearest first) that we don't have yet, in batches. A tile that was cut off
     * at the edge of your range is asked again after you moved, so the visible part grows with you.
     */
    public static void want(String dim, int zoom, List<long[]> wanted, double playerX, double playerZ) {
        long now = System.currentTimeMillis();
        PENDING.values().removeIf(t -> now - t > 10_000);
        if (now - lastSend < 200 || PENDING.size() >= MAX_PENDING) return;
        List<Long> batch = new ArrayList<>();
        for (long[] t : wanted) {
            String k = key(dim, zoom, (int) t[0], (int) t[1]);
            if (PENDING.containsKey(k)) continue;
            Entry e = TILES.get(k);
            if (e != null && !(e.masked && Math.hypot(e.fetchX - playerX, e.fetchZ - playerZ) > 48)) continue;
            batch.add(((long) (int) t[0] << 32) | ((int) t[1] & 0xFFFFFFFFL));
            PENDING.put(k, now);
            if (batch.size() >= 32 || PENDING.size() >= MAX_PENDING) break;
        }
        if (batch.isEmpty() || !ClientPlayNetworking.canSend(C2S.WorldMapTiles.ID)) return;
        lastSend = now;
        ClientPlayNetworking.send(new C2S.WorldMapTiles(dim, zoom, batch));
    }

    /** A texture that darkens every pixel of this tile that is not {@code biome}. */
    public static Identifier highlightTexture(Entry e, String biome) {
        if (biome.equals(e.hlBiome) && e.hlTexture != null) return e.hlTexture;
        NativeImage img = new NativeImage(Tile.SIZE, Tile.SIZE, false);
        for (int z = 0; z < Tile.SIZE; z++)
            for (int x = 0; x < Tile.SIZE; x++) {
                String b = e.biome(x, z);
                img.setPixel(x, z, b == null || b.equals(biome) ? 0 : 0xC0101014);
            }
        if (e.hlDynamic != null && e.hlDynamic.getPixels() != null) {
            e.hlDynamic.setPixels(img);
            e.hlDynamic.upload();
        } else {
            e.hlDynamic = new DynamicTexture(() -> "World map highlight", img);
            e.hlTexture = SmartphoneMod.id("dynamic/worldmap_hl_" + (counter++));
            Minecraft.getInstance().getTextureManager().register(e.hlTexture, e.hlDynamic);
        }
        e.hlBiome = biome;
        return e.hlTexture;
    }

    private static void release(Entry e) {
        Minecraft.getInstance().getTextureManager().release(e.texture);
        if (e.hlTexture != null) Minecraft.getInstance().getTextureManager().release(e.hlTexture);
    }

    public static boolean pending(String dim, int zoom, int x, int z) {
        return PENDING.containsKey(key(dim, zoom, x, z));
    }

    /** A tile arrived: turn it into a texture (unknown pixels stay transparent). */
    public static void receive(S2C.WorldMapTile t) {
        String k = key(t.dimension(), t.zoom(), t.x(), t.z());
        PENDING.remove(k);
        byte[] pixels;
        try {
            pixels = Tile.inflate(t.pixels());
        } catch (Exception e) {
            return;
        }
        int[] colors = new int[t.palette().size()];
        for (int i = 0; i < colors.length; i++) colors[i] = BiomeColors.color(t.palette().get(i));
        NativeImage img = new NativeImage(Tile.SIZE, Tile.SIZE, false);
        for (int z = 0; z < Tile.SIZE; z++) {
            for (int x = 0; x < Tile.SIZE; x++) {
                int i = pixels[z * Tile.SIZE + x] & 0xFF;
                img.setPixel(x, z, i == Tile.UNKNOWN || i >= colors.length ? 0 : colors[i]);
            }
        }
        Entry old = TILES.remove(k);
        Identifier id = old != null ? old.texture : SmartphoneMod.id("dynamic/worldmap_" + (counter++));
        DynamicTexture tex;
        if (old != null && old.dynamic.getPixels() != null) {
            old.dynamic.setPixels(img);
            old.dynamic.upload();
            tex = old.dynamic;
        } else {
            tex = new DynamicTexture(() -> "World map tile", img);
            Minecraft.getInstance().getTextureManager().register(id, tex);
        }
        var p = Minecraft.getInstance().player;
        Entry ne = new Entry(id, tex, t.palette(), pixels, t.masked(), p == null ? 0 : p.getX(), p == null ? 0 : p.getZ());
        if (old != null) { // reuse its highlight texture (redrawn on next use)
            ne.hlTexture = old.hlTexture;
            ne.hlDynamic = old.hlDynamic;
        }
        TILES.put(k, ne);
        while (TILES.size() > MAX_TILES) {
            var eldest = TILES.entrySet().iterator().next();
            release(eldest.getValue());
            TILES.remove(eldest.getKey());
        }
    }

    public static void clear() {
        for (Entry e : TILES.values()) release(e);
        TILES.clear();
        PENDING.clear();
        info = null;
    }
}
