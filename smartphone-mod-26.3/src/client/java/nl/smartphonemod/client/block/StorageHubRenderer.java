package nl.smartphonemod.client.block;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import nl.smartphonemod.storage.StorageHubBlock;
import nl.smartphonemod.storage.StorageHubBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * The hub's display: the 9 item types the network holds most of, with their counts, how many containers are linked
 * and how full it is. The glass, tiles and title are the block texture; this draws the live part.
 */
public class StorageHubRenderer implements BlockEntityRenderer<StorageHubBlockEntity, StorageHubRenderer.State> {
    public static class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        final ItemStackRenderState[] items = new ItemStackRenderState[9];
        final String[] counts = new String[9];
        int shown, chests, fill;
        float pulse;
        boolean near;

        State() {
            for (int i = 0; i < 9; i++) items[i] = new ItemStackRenderState();
        }
    }

    /** Display in model pixels: x 1..15, y 1..15 (top at 15), front at z 1. */
    private static final ScreenText.Plane DISPLAY = new ScreenText.Plane(15, 15, 1);
    /** Per hub: last seen remote-open counter and when it changed (client clock). */
    private static final Map<BlockPos, long[]> PULSES = new HashMap<>();

    private final ItemModelResolver resolver;

    public StorageHubRenderer(BlockEntityRendererProvider.Context context) {
        this.resolver = context.itemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    static String compact(long n) {
        if (n < 1000) return Long.toString(n);
        if (n < 1_000_000) return trim(n / 1000.0) + "k";
        return trim(n / 1_000_000.0) + "M";
    }

    private static String trim(double v) {
        return v >= 100 ? Long.toString(Math.round(v)) : String.format(java.util.Locale.GERMANY, "%.1f", v).replace(",0", "");
    }

    @Override
    public void extractRenderState(StorageHubBlockEntity be, State state, float partialTicks, Vec3 cameraPosition,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress);
        var bs = be.getBlockState();
        state.facing = bs.hasProperty(StorageHubBlock.FACING) ? bs.getValue(StorageHubBlock.FACING) : Direction.NORTH;
        state.near = cameraPosition.distanceToSqr(Vec3.atCenterOf(be.getBlockPos())) < 32 * 32; // too small to read further away
        var list = be.display();
        state.shown = Math.min(9, list.size());
        if (state.near) {
            for (int i = 0; i < state.shown; i++) {
                resolver.updateForTopItem(state.items[i], list.get(i).item(), ItemDisplayContext.GUI, be.getLevel(), null, i);
                state.counts[i] = compact(list.get(i).count());
            }
        }
        state.chests = be.displayChests();
        state.fill = be.displayFill();
        long now = System.currentTimeMillis();
        long[] p = PULSES.computeIfAbsent(be.getBlockPos().immutable(), k -> new long[]{be.remoteOpens(), 0});
        if (p[0] != be.remoteOpens()) {
            p[0] = be.remoteOpens();
            p[1] = now;
        }
        long age = now - p[1];
        state.pulse = age < 1500 ? (float) (0.5 + 0.5 * Math.sin(age / 1500.0 * Math.PI * 6)) * (1 - age / 1500f) : 0;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        pose.pushPose();
        ScreenText.face(pose, state.facing);
        if (state.near) {
            ScreenText.draw(pose, out, DISPLAY, Component.translatableWithFallback("smartphone.hub.screen.title", "Opslag")
                    .withStyle(s -> s.withFont(ScreenText.UI)), 1.1f, 0.45f, 0.075f, 0xFFEBF5F5, false);
            Component kisten = Component.translatableWithFallback("smartphone.hub.screen.chests", "%s kisten", state.chests)
                    .withStyle(s -> s.withFont(ScreenText.UI));
            ScreenText.draw(pose, out, DISPLAY, kisten, 13.2f, 0.62f, 0.055f, 0xFF8CDCCD, true);
            for (int i = 0; i < state.shown; i++) {
                float x = 0.8f + (i % 3) * 4.2f, y = 2.0f + (i / 3) * 3.55f;
                pose.pushPose();
                pose.translate((15 - (x + 1.95f)) / 16f, (15 - (y + 1.2f)) / 16f, (1 - 0.15f) / 16f);
                pose.rotate(Axis.YP.rotationDegrees(180));
                float s = 1.9f / 16f;
                pose.scale(s, s, s * 0.02f);
                state.items[i].submit(pose, out, ScreenText.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
                pose.popPose();
                Component n = ScreenText.ui(state.counts[i]);
                ScreenText.draw(pose, out, DISPLAY, n, x + 1.95f - ScreenText.width(n) * 0.05f / 2, y + 2.3f, 0.05f, 0xFFE6F0F0, false);
            }
        }
        float w = 12.4f * Math.max(0, Math.min(100, state.fill)) / 100f;
        if (w > 0.05f) ScreenText.rect(pose, out, DISPLAY, 0.8f, 12.9f, 0.8f + w, 13.45f, 0xFF2EE6C8);
        if (state.pulse > 0.01f) {
            // flash on the light pad on top (model x 6..10, z 6..10, y 16.25)
            pose.pushPose();
            pose.translate(6 / 16f, 16.3f / 16f, 10 / 16f);
            pose.rotate(Axis.XP.rotationDegrees(-90)); // lie flat, facing up
            pose.scale(1 / 128f, 1 / 128f, 1 / 128f);
            int a = (int) (state.pulse * 230);
            out.submitTextBackground(pose, 0, 0, 32, 32, (a << 24) | 0xE8FFFB, net.minecraft.client.gui.Font.DisplayMode.POLYGON_OFFSET, ScreenText.FULL_BRIGHT);
            pose.popPose();
        }
        pose.popPose();
    }
}
