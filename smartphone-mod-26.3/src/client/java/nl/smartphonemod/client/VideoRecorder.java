package nl.smartphonemod.client;

import com.mojang.blaze3d.platform.NativeImage;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.network.C2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.jcodec.api.SequenceEncoder;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.model.ColorSpace;
import org.jcodec.common.model.Picture;
import org.jcodec.common.model.Rational;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Records a short video in the camera: 10 frames per second of the world only (no viewfinder, HUD or hand: the frame
 * is grabbed right after the world is drawn), cropped to the viewfinder and shrunk to 256×128, each frame a small JPEG.
 * The result is uploaded (to share in chats) and saved as .mp4 next to your photos.
 */
public final class VideoRecorder {
    public static final int FPS = 10, MAX_SECONDS = 15, WIDTH = 256, HEIGHT = 128;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Smartphone-Video");
        t.setDaemon(true);
        return t;
    });

    private static boolean recording;
    private static long startedAt, nextFrameAt;
    private static final List<byte[]> FRAMES = new ArrayList<>();
    private static float fx0, fy0, fx1 = 1, fy1 = 1;
    /** The last upload, kept until the server tells us its id (so we don't download it again). */
    private static byte[] pending;

    private VideoRecorder() {}

    public static void init() {
        LevelRenderEvents.END_MAIN.register(ctx -> capture());
    }

    public static boolean recording() {
        return recording;
    }

    public static float seconds() {
        return recording ? (System.currentTimeMillis() - startedAt) / 1000f : 0;
    }

    public static void start(float x0, float y0, float x1, float y1) {
        if (recording) return;
        fx0 = x0;
        fy0 = y0;
        fx1 = x1;
        fy1 = y1;
        synchronized (FRAMES) {
            FRAMES.clear();
        }
        recording = true;
        startedAt = System.currentTimeMillis();
        nextFrameAt = startedAt;
    }

    /** Called every client tick: stops at the time limit. */
    public static void tick() {
        if (recording && System.currentTimeMillis() - startedAt >= MAX_SECONDS * 1000L) stop();
    }

    private static void capture() {
        if (!recording) return;
        long now = System.currentTimeMillis();
        if (now < nextFrameAt) return;
        nextFrameAt = Math.max(nextFrameAt + 1000 / FPS, now - 50);
        Minecraft mc = Minecraft.getInstance();
        var target = mc.gameRenderer.mainRenderTarget();
        int down = 1;
        while (target.width / (down + 1) >= 512 && target.width % (down + 1) == 0 && target.height % (down + 1) == 0) down++;
        try {
            Screenshot.takeScreenshot(target, down, image -> {
                BufferedImage small;
                try (image) {
                    small = shrink(image);
                }
                WORKER.execute(() -> {
                    try {
                        byte[] jpeg = jpeg(small, 0.62f);
                        synchronized (FRAMES) {
                            if (FRAMES.size() < MAX_SECONDS * FPS) FRAMES.add(jpeg);
                        }
                    } catch (Exception e) {
                        SmartphoneMod.LOGGER.warn("Video frame failed", e);
                    }
                });
            });
        } catch (Exception e) {
            SmartphoneMod.LOGGER.warn("Video frame failed", e);
        }
    }

    /** Area-averaged crop + downscale of the viewfinder part of the frame. */
    private static BufferedImage shrink(NativeImage src) {
        int ox = (int) (src.getWidth() * fx0), oy = (int) (src.getHeight() * fy0);
        int sw = Math.max(1, Math.min(src.getWidth() - ox, (int) (src.getWidth() * (fx1 - fx0))));
        int sh = Math.max(1, Math.min(src.getHeight() - oy, (int) (src.getHeight() * (fy1 - fy0))));
        BufferedImage out = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        float sx = sw / (float) WIDTH, sy = sh / (float) HEIGHT;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int x0 = (int) (x * sx), x1 = Math.max(x0 + 1, (int) ((x + 1) * sx));
                int y0 = (int) (y * sy), y1 = Math.max(y0 + 1, (int) ((y + 1) * sy));
                long r = 0, g = 0, b = 0, n = 0;
                for (int yy = y0; yy < y1; yy++)
                    for (int xx = x0; xx < x1; xx++) {
                        int argb = src.getPixel(ox + xx, oy + yy);
                        r += (argb >> 16) & 255;
                        g += (argb >> 8) & 255;
                        b += argb & 255;
                        n++;
                    }
                out.setRGB(x, y, (int) ((r / n) << 16 | (g / n) << 8 | (b / n)));
            }
        }
        return out;
    }

    /** Stops, then packs, uploads and saves the video in the background. */
    public static void stop() {
        if (!recording) return;
        recording = false;
        Minecraft mc = Minecraft.getInstance();
        WORKER.execute(() -> {
            List<byte[]> frames;
            synchronized (FRAMES) {
                frames = new ArrayList<>(FRAMES);
                FRAMES.clear();
            }
            if (frames.size() < 3) return; // too short to keep
            byte[] data = pack(frames, FPS);
            int fps = FPS;
            while (data.length > C2S.MAX_VIDEO_BYTES && frames.size() > 3) { // very busy scenes: drop every other frame
                List<byte[]> half = new ArrayList<>();
                for (int i = 0; i < frames.size(); i += 2) half.add(frames.get(i));
                frames = half;
                fps = Math.max(1, fps / 2);
                data = pack(frames, fps);
            }
            byte[] packed = data;
            Path mp4 = saveMp4(mc, frames, fps);
            mc.execute(() -> {
                pending = packed;
                if (ClientPlayNetworking.canSend(C2S.VideoUpload.ID)) ClientPlayNetworking.send(new C2S.VideoUpload(packed));
                if (mp4 != null) nl.smartphonemod.client.hud.Notifications.post("camera",
                        net.minecraft.network.chat.Component.translatable("smartphone.camera.video_saved"),
                        net.minecraft.network.chat.Component.literal(mp4.getFileName().toString()), false);
            });
        });
    }

    /** The server stored our upload under {@code id}. */
    public static void stored(long id) {
        if (pending != null) VideoCache.putLocal(id, pending);
        pending = null;
    }

    static byte[] pack(List<byte[]> frames, int fps) {
        int size = 20;
        for (byte[] f : frames) size += 4 + f.length;
        ByteBuffer b = ByteBuffer.allocate(size);
        b.putInt(0x53505631).putInt(WIDTH).putInt(HEIGHT).putInt(fps).putInt(frames.size());
        for (byte[] f : frames) b.putInt(f.length).put(f);
        return b.array();
    }

    private static byte[] jpeg(BufferedImage img, float quality) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(img, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /** Saves the frames as .mp4 in .minecraft/screenshots/smartphone/ (on the worker thread). */
    public static Path saveMp4(Minecraft mc, List<byte[]> frames, int fps) {
        try {
            Path dir = mc.gameDirectory.toPath().resolve("screenshots").resolve("smartphone");
            Files.createDirectories(dir);
            Path file = dir.resolve("video-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".mp4");
            SequenceEncoder enc = SequenceEncoder.createWithFps(NIOUtils.writableChannel(file.toFile()), Rational.R(fps, 1));
            for (byte[] f : frames) {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(f));
                if (img == null) continue;
                int w = img.getWidth() & ~1, h = img.getHeight() & ~1;
                Picture pic = Picture.create(w, h, ColorSpace.RGB);
                byte[] d = pic.getPlaneData(0);
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) {
                        int rgb = img.getRGB(x, y), o = (y * w + x) * 3;
                        d[o] = (byte) (((rgb >> 16) & 0xFF) - 128);
                        d[o + 1] = (byte) (((rgb >> 8) & 0xFF) - 128);
                        d[o + 2] = (byte) ((rgb & 0xFF) - 128);
                    }
                enc.encodeNativeFrame(pic);
            }
            enc.finish();
            return file;
        } catch (Exception e) {
            SmartphoneMod.LOGGER.warn("Could not save the video as MP4", e);
            return null;
        }
    }

    /** Exports a downloaded video (e.g. one you received) as .mp4, in the background; calls back with the file. */
    public static void exportMp4(VideoCache.Video v, java.util.function.Consumer<Path> done) {
        Minecraft mc = Minecraft.getInstance();
        List<byte[]> frames = new ArrayList<>(v.jpegFrames());
        WORKER.execute(() -> {
            Path p = saveMp4(mc, frames, v.fps);
            mc.execute(() -> done.accept(p));
        });
    }
}
