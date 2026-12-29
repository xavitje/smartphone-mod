package nl.smartphonemod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import nl.smartphonemod.SmartphoneMod;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;

import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Grabs a small copy of the game picture without slowing the game down: the GPU scales the frame down (in halving
 * steps, so it stays smooth) and only that small picture is read back, when the GPU is done with it. Vanilla's
 * screenshot code reads back and walks through the whole full-size frame on the render thread, which made video calls
 * and video recording stutter.
 */
public final class FrameGrabber implements AutoCloseable {
    /** Pixels as 0xRRGGBB, top row first. */
    public record Frame(int width, int height, int[] rgb) {}

    private final String name;
    private final int height;
    private int srcW, srcH, w, h;
    private final List<GpuTexture> textures = new ArrayList<>();
    private final List<GpuTextureView> views = new ArrayList<>();
    private GpuBuffer buffer;
    private volatile boolean busy;

    /** @param height height of the picture handed back (the width follows the screen's shape) */
    public FrameGrabber(String name, int height) {
        this.name = name;
        this.height = height;
    }

    /**
     * Starts a grab of what {@code source} shows now (call on the render thread, e.g. right after the world is drawn).
     * {@code done} runs later on the render thread with the picture; keep it short and hand heavy work to a worker.
     * Returns false (and does nothing) while the previous grab is still on its way.
     */
    public boolean grab(RenderTarget source, Consumer<Frame> done) {
        if (busy || source.getColorTexture() == null || source.width <= 0 || source.height <= 0) return false;
        try {
            if (source.width != srcW || source.height != srcH || buffer == null) setUp(source.width, source.height);
            busy = true;
            var device = RenderSystem.getDevice();
            GpuTextureView from = source.getColorTextureView();
            for (GpuTextureView to : views) {
                try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> name + " scale", RenderPassLayouts.COLOR_ONLY, to)) {
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.TRACY_BLIT, pass.activeSubpass()));
                    pass.setUniform("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                    pass.draw(3, 1, 0, 0);
                }
                from = to;
            }
            int fw = w, fh = h;
            GpuBuffer buf = buffer;
            device.createCommandEncoder().copyTextureToBuffer(textures.get(textures.size() - 1), buf, 0L, 0);
            RenderSystem.queueFencedTask(() -> { // 26.4: the read-back runs once the copy's fence passes
                try {
                    int[] raw = new int[fw * fh];
                    try (GpuBufferSlice.MappedView view = buf.map(true, false)) {
                        view.data().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(raw);
                    }
                    int[] rgb = new int[fw * fh];
                    for (int y = 0; y < fh; y++) { // bottom row comes first from the GPU; bytes are R, G, B, A
                        int from0 = (fh - 1 - y) * fw, to0 = y * fw;
                        for (int x = 0; x < fw; x++) {
                            int p = raw[from0 + x];
                            rgb[to0 + x] = (p & 0xFF) << 16 | (p & 0xFF00) | (p >> 16 & 0xFF);
                        }
                    }
                    busy = false;
                    done.accept(new Frame(fw, fh, rgb));
                } catch (Exception e) {
                    busy = false;
                    SmartphoneMod.LOGGER.warn("{}: could not read the frame", name, e);
                }
            });
            return true;
        } catch (Exception e) {
            busy = false;
            SmartphoneMod.LOGGER.warn("{}: could not grab the frame", name, e);
            return false;
        }
    }

    /** Scale steps: halve the size until the next halving would go below the wanted height, then the final size. */
    private void setUp(int sw, int sh) {
        close();
        srcW = sw;
        srcH = sh;
        h = Math.min(height, sh);
        w = Math.max(1, Math.round(sw * (h / (float) sh)));
        var device = RenderSystem.getDevice();
        List<int[]> sizes = new ArrayList<>();
        int cw = sw, ch = sh;
        while (ch / 2 >= h * 2) {
            cw /= 2;
            ch /= 2;
            sizes.add(new int[]{cw, ch});
        }
        sizes.add(new int[]{w, h});
        for (int[] s : sizes) {
            GpuTexture t = device.createTexture(name, 15, GpuFormat.RGBA8_UNORM, s[0], s[1], 1, 1);
            textures.add(t);
            views.add(device.createTextureView(t));
        }
        buffer = device.createBuffer(() -> name + " buffer", 9, (long) w * h * 4);
    }

    @Override
    public void close() {
        if (busy) return; // still in use by the GPU; the next setUp or close will do it
        for (GpuTextureView v : views) v.close();
        for (GpuTexture t : textures) t.close();
        views.clear();
        textures.clear();
        if (buffer != null) buffer.close();
        buffer = null;
    }

    /** Area average of the middle {@code cw x ch} part of a frame, scaled to {@code ow x oh} (both as 0xRRGGBB). */
    public static int[] cropScale(Frame f, int cw, int ch, int ow, int oh) {
        cw = Math.min(cw, f.width());
        ch = Math.min(ch, f.height());
        int ox = (f.width() - cw) / 2, oy = (f.height() - ch) / 2;
        int[] out = new int[ow * oh];
        float sx = cw / (float) ow, sy = ch / (float) oh;
        for (int y = 0; y < oh; y++) {
            int y0 = (int) (y * sy), y1 = Math.max(y0 + 1, (int) ((y + 1) * sy));
            for (int x = 0; x < ow; x++) {
                int x0 = (int) (x * sx), x1 = Math.max(x0 + 1, (int) ((x + 1) * sx));
                int r = 0, g = 0, b = 0, n = 0;
                for (int yy = y0; yy < y1; yy++) {
                    int row = (oy + yy) * f.width() + ox;
                    for (int xx = x0; xx < x1; xx++) {
                        int p = f.rgb()[row + xx];
                        r += p >> 16 & 255;
                        g += p >> 8 & 255;
                        b += p & 255;
                        n++;
                    }
                }
                out[y * ow + x] = (r / n) << 16 | (g / n) << 8 | (b / n);
            }
        }
        return out;
    }
}
