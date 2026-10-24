package nl.smartphonemod.client.block;

import com.mojang.blaze3d.vertex.PoseStack;
import nl.smartphonemod.block.AtmBlock;
import nl.smartphonemod.block.AtmBlockEntity;
import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.network.C2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * The ATM's screen (the static part is the block texture): the clock, and your own balance when you stand at it.
 * Each player only ever sees their own balance, on their own computer.
 */
public class AtmRenderer implements BlockEntityRenderer<AtmBlockEntity, AtmRenderer.State> {
    public static class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        String amount;
        String time;
        boolean near;
    }

    /** Screen in model pixels: x 2..14, y 18..27 (top at 27), front at z 3.4. */
    private static final ScreenText.Plane SCREEN = new ScreenText.Plane(14, 27, 3.4f);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static long lastPeek;

    public AtmRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(AtmBlockEntity be, State state, float partialTicks, Vec3 cameraPosition,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress);
        var bs = be.getBlockState();
        state.facing = bs.hasProperty(AtmBlock.FACING) ? bs.getValue(AtmBlock.FACING) : Direction.NORTH;
        state.time = LocalTime.now().format(HM);
        var player = Minecraft.getInstance().player;
        state.near = player != null && player.distanceToSqr(Vec3.atCenterOf(be.getBlockPos())) < 6 * 6;
        if (state.near) {
            long now = System.currentTimeMillis();
            if (now - lastPeek > 8000) {
                lastPeek = now;
                ClientPlayNetworking.send(new C2S.AtmPeek(be.getBlockPos()));
            }
            state.amount = ClientPhoneState.balanceKnown ? String.format(java.util.Locale.GERMANY, "%,d", ClientPhoneState.balance) : "···";
        }
    }

    private static Component tr(String key, String fallback) {
        return Component.translatableWithFallback(key, fallback).withStyle(s -> s.withFont(ScreenText.UI));
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        pose.pushPose();
        ScreenText.face(pose, state.facing);
        ScreenText.draw(pose, out, SCREEN, ScreenText.ui(state.time), 11.4f, 0.55f, 0.075f, 0xFFBFC8DC, true);
        ScreenText.draw(pose, out, SCREEN, tr("smartphone.atm.screen.balance", "Saldo"), 1.2f, 2.5f, 0.06f, 0xFFDCE4FF, false);
        Component deposit = tr("smartphone.atm.screen.deposit", "Storten"), withdraw = tr("smartphone.atm.screen.withdraw", "Opnemen");
        ScreenText.draw(pose, out, SCREEN, deposit, 3.25f - ScreenText.width(deposit) * 0.065f / 2, 6.85f, 0.065f, 0xFF141E3C, false);
        ScreenText.draw(pose, out, SCREEN, withdraw, 8.75f - ScreenText.width(withdraw) * 0.065f / 2, 6.85f, 0.065f, 0xFFFFFFFF, false);
        Component amount = state.near ? ScreenText.ui(state.amount)
                : Component.translatableWithFallback("smartphone.atm.screen.welcome", "Welkom").withStyle(s -> s.withFont(ScreenText.UI));
        ScreenText.draw(pose, out, SCREEN, amount, 2.6f, 3.75f, state.near ? 0.16f : 0.13f, 0xFFFFFFFF, false);
        pose.popPose();
    }

    /** The screen is in the upper block, so don't hide it when only the lower block is off screen. */
    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }
}
