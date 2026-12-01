package nl.smartphonemod.worldmap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * One map tile: 64×64 pixels, each an index into {@code palette} (biome ids). {@link #UNKNOWN} = not visible to this
 * player (outside their range). Zoom 0: 1 pixel = 4 blocks, zoom 1: 16, zoom 2: 64.
 */
public record Tile(List<String> palette, byte[] pixels) {
    public static final int SIZE = 64, PIXELS = SIZE * SIZE, MAX_ZOOM = 2;
    public static final int UNKNOWN = 255;

    /** Blocks per pixel at a zoom level. */
    public static int blocksPerPixel(int zoom) {
        return 4 << (2 * zoom);
    }

    /** Blocks covered by one tile (along one side). */
    public static int span(int zoom) {
        return SIZE * blocksPerPixel(zoom);
    }

    public int index(int px, int pz) {
        return pixels[pz * SIZE + px] & 0xFF;
    }

    public byte[] compressedPixels() {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(pixels);
        d.finish();
        byte[] buf = new byte[PIXELS + 64];
        int n = d.deflate(buf);
        d.end();
        return java.util.Arrays.copyOf(buf, n);
    }

    public static byte[] inflate(byte[] data) {
        Inflater i = new Inflater();
        i.setInput(data);
        byte[] out = new byte[PIXELS];
        try {
            int n = i.inflate(out);
            if (n != PIXELS) throw new IllegalArgumentException("bad tile");
        } catch (DataFormatException e) {
            throw new IllegalArgumentException(e);
        } finally {
            i.end();
        }
        return out;
    }

    /** File format for the cache: version, palette, compressed pixels. */
    public byte[] toBytes() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(1);
            out.writeByte(palette.size());
            for (String id : palette) out.writeUTF(id);
            byte[] c = compressedPixels();
            out.writeInt(c.length);
            out.write(c);
        }
        return bytes.toByteArray();
    }

    public static Tile fromBytes(byte[] data) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            if (in.readByte() != 1) throw new IOException("old tile format");
            int n = in.readUnsignedByte();
            List<String> palette = new ArrayList<>(n);
            for (int i = 0; i < n; i++) palette.add(in.readUTF());
            byte[] c = new byte[in.readInt()];
            in.readFully(c);
            return new Tile(palette, inflate(c));
        }
    }

    /** A copy with the pixels for which {@code visible} is false set to UNKNOWN. */
    public Tile masked(java.util.function.BiPredicate<Integer, Integer> visible) {
        byte[] out = pixels.clone();
        for (int z = 0; z < SIZE; z++)
            for (int x = 0; x < SIZE; x++)
                if (!visible.test(x, z)) out[z * SIZE + x] = (byte) UNKNOWN;
        return new Tile(palette, out);
    }
}
