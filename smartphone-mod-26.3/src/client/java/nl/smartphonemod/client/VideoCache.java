package nl.smartphonemod.client;

import com.mojang.blaze3d.platform.NativeImage;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.network.C2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Videos from the camera: downloads them (or only their first frame) on demand. A video is kept as its JPEG frames and
 * one texture that shows the current frame; a frame is decoded only when it is shown.
 */
public final class VideoCache {
    /** A downloaded video. {@link #show} puts frame {@code i} on {@link #texture()}. */
    public static final class Video {
        public final long id;
        public final int width, height, fps;
        final List<byte[]> frames;
        private final Identifier texture;
        private DynamicTexture dynamic;
        private int shown = -1;

        Video(long id, int width, int height, int fps, List<byte[]> frames) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.fps = fps;
            this.frames = frames;
            this.texture = SmartphoneMod.id("dynamic/video_" + id);
        }

        public int frameCount() {
            return frames.size();
        }

        public List<byte[]> jpegFrames() {
            return frames;
        }

        public float seconds() {
            return frames.size() / (float) fps;
        }

        public Identifier texture() {
            return texture;
        }

        /** Makes {@code i} the current frame of the texture (decoding it if needed). */
        public void show(int i) {
            i = Math.max(0, Math.min(frames.size() - 1, i));
            if (i == shown && dynamic != null) return;
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(frames.get(i)));
                if (img == null) return;
                if (dynamic == null) {
                    dynamic = new DynamicTexture(() -> "Phone video " + id, new NativeImage(width, height, false));
                    Minecraft.getInstance().getTextureManager().register(texture, dynamic);
                }
                NativeImage px = dynamic.getPixels();
                if (px == null) return;
                int w = Math.min(width, img.getWidth()), h = Math.min(height, img.getHeight());
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) px.setPixel(x, y, 0xFF000000 | img.getRGB(x, y));
                dynamic.upload();
                shown = i;
            } catch (Exception e) {
                SmartphoneMod.LOGGER.warn("Could not decode video frame", e);
            }
        }

        void release() {
            if (dynamic != null) Minecraft.getInstance().getTextureManager().release(texture);
            dynamic = null;
        }
    }

    public record Thumb(Identifier texture, int width, int height) {}

    private static final int MAX_VIDEOS = 3, MAX_THUMBS = 40;
    private static final LinkedHashMap<Long, Video> VIDEOS = new LinkedHashMap<>(4, 0.75f, true);
    private static final LinkedHashMap<Long, Thumb> THUMBS = new LinkedHashMap<>(16, 0.75f, true);
    private static final Map<String, Long> ASKED = new HashMap<>();

    private VideoCache() {}

    private static void ask(long id, boolean thumb) {
        String key = id + (thumb ? "t" : "v");
        long now = System.currentTimeMillis();
        if (now - ASKED.getOrDefault(key, 0L) < 5000) return;
        ASKED.put(key, now);
        if (ClientPlayNetworking.canSend(C2S.VideoRequest.ID)) ClientPlayNetworking.send(new C2S.VideoRequest(id, thumb));
    }

    public static Video get(long id) {
        if (id <= 0) return null;
        Video v = VIDEOS.get(id);
        if (v == null) ask(id, false);
        return v;
    }

    public static Thumb thumb(long id) {
        if (id <= 0) return null;
        Thumb t = THUMBS.get(id);
        if (t == null) ask(id, true);
        return t;
    }

    /** Our own fresh recording: available right away, without downloading it again. */
    public static void putLocal(long id, byte[] data) {
        receive(id, false, data);
    }

    public static void receive(long id, boolean thumb, byte[] data) {
        try {
            if (thumb) {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(data));
                if (img == null) return;
                NativeImage ni = new NativeImage(img.getWidth(), img.getHeight(), false);
                for (int y = 0; y < img.getHeight(); y++)
                    for (int x = 0; x < img.getWidth(); x++) ni.setPixel(x, y, 0xFF000000 | img.getRGB(x, y));
                Identifier tex = SmartphoneMod.id("dynamic/video_thumb_" + id);
                Minecraft.getInstance().getTextureManager().register(tex, new DynamicTexture(() -> "Video thumb " + id, ni));
                THUMBS.put(id, new Thumb(tex, img.getWidth(), img.getHeight()));
                while (THUMBS.size() > MAX_THUMBS) {
                    var e = THUMBS.entrySet().iterator().next();
                    Minecraft.getInstance().getTextureManager().release(e.getValue().texture());
                    THUMBS.remove(e.getKey());
                }
                return;
            }
            Video v = decode(id, data);
            if (v == null) return;
            Video old = VIDEOS.put(id, v);
            if (old != null) old.release();
            while (VIDEOS.size() > MAX_VIDEOS) {
                var e = VIDEOS.entrySet().iterator().next();
                e.getValue().release();
                VIDEOS.remove(e.getKey());
            }
        } catch (Exception e) {
            SmartphoneMod.LOGGER.warn("Could not read video {}", id, e);
        }
    }

    /** Reads the "SPV1" container (see C2S.VideoUpload). */
    static Video decode(long id, byte[] data) {
        ByteBuffer b = ByteBuffer.wrap(data);
        if (data.length < 20 || b.getInt() != 0x53505631) return null;
        int w = b.getInt(), h = b.getInt(), fps = b.getInt(), n = b.getInt();
        List<byte[]> frames = new ArrayList<>(n);
        for (int i = 0; i < n && b.remaining() >= 4; i++) {
            int len = b.getInt();
            if (len <= 0 || len > b.remaining()) break;
            byte[] f = new byte[len];
            b.get(f);
            frames.add(f);
        }
        if (frames.isEmpty() || w <= 0 || h <= 0) return null;
        return new Video(id, w, h, Math.max(1, fps), frames);
    }

    public static void clear() {
        for (Video v : VIDEOS.values()) v.release();
        VIDEOS.clear();
        for (Thumb t : THUMBS.values()) Minecraft.getInstance().getTextureManager().release(t.texture());
        THUMBS.clear();
        ASKED.clear();
    }
}
