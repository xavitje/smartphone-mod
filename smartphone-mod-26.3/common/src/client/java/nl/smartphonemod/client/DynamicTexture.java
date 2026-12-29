package nl.smartphonemod.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A CPU image plus its GPU copy, registered under an id. Minecraft 26.4 removed its own DynamicTexture;
 * this keeps the old calls (getPixels, setPixels, upload) and frees the GPU texture on {@link #release}.
 */
public final class DynamicTexture implements AutoCloseable {
    private static final Map<Identifier, DynamicTexture> REGISTERED = new HashMap<>();

    private NativeImage pixels;
    private final TextureResources gpu;

    public DynamicTexture(Supplier<String> label, NativeImage image) {
        pixels = image;
        gpu = TextureResources.from2dImage(label, image);
    }

    public DynamicTexture(Supplier<String> label, int width, int height, boolean clear) {
        this(label, new NativeImage(width, height, clear));
    }

    public NativeImage getPixels() {
        return pixels;
    }

    /** Swaps the CPU image (same size as before); call {@link #upload()} to show it. */
    public void setPixels(NativeImage image) {
        if (pixels != null && pixels != image) pixels.close();
        pixels = image;
    }

    public void upload() {
        if (pixels != null) pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), gpu.texture());
    }

    /** Makes this texture drawable under {@code id}, closing whatever was registered there before. */
    public void register(Identifier id) {
        DynamicTexture old = REGISTERED.put(id, this);
        if (old != null && old != this) old.close();
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(gpu));
    }

    /** Unregisters {@code id} and frees its texture, like the old TextureManager#release did. */
    public static void release(Identifier id) {
        Minecraft.getInstance().getTextureManager().release(id);
        DynamicTexture t = REGISTERED.remove(id);
        if (t != null) t.close();
    }

    @Override
    public void close() {
        gpu.close();
        if (pixels != null) pixels.close();
        pixels = null;
    }
}
