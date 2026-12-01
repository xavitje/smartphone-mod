package nl.smartphonemod.client.block;

import com.mojang.blaze3d.vertex.PoseStack;
import nl.smartphonemod.smarthome.SmartSwitchBlock;
import nl.smartphonemod.smarthome.SmartSwitchBlockEntity;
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

/** The live part of a smart switch's screen: its name and "On" / "Off" under the big switch. */
public class SmartSwitchRenderer implements BlockEntityRenderer<SmartSwitchBlockEntity, SmartSwitchRenderer.State> {
    public static class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        String name = "", room = "";
        boolean on, near;
    }

    /** Display in model pixels: x 1..15, y 1..15, front at z 1 (like the storage hub). */
    private static final ScreenText.Plane DISPLAY = new ScreenText.Plane(15, 15, 1);

    public SmartSwitchRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(SmartSwitchBlockEntity be, State state, float partialTicks, Vec3 cameraPosition,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress);
        var bs = be.getBlockState();
        state.facing = bs.hasProperty(SmartSwitchBlock.FACING) ? bs.getValue(SmartSwitchBlock.FACING) : Direction.NORTH;
        state.on = bs.hasProperty(SmartSwitchBlock.POWERED) && bs.getValue(SmartSwitchBlock.POWERED);
        state.name = be.displayName();
        state.room = be.room();
        state.near = cameraPosition.distanceToSqr(Vec3.atCenterOf(be.getBlockPos())) < 24 * 24;
    }

    @Override
    public void submit(State st, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (!st.near) return;
        pose.pushPose();
        ScreenText.face(pose, st.facing);
        Component name = ScreenText.ui(st.name).copy().withStyle(s -> s.withFont(ScreenText.UI).withBold(true));
        float size = Math.min(0.085f, 11.5f / Math.max(1, ScreenText.width(name)));
        ScreenText.draw(pose, out, DISPLAY, name, 7 - ScreenText.width(name) * size / 2, 9.25f, size, 0xFFFFFFFF, false);
        Component state = Component.translatable(st.on ? "smartphone.smart.on" : "smartphone.smart.off").withStyle(s -> s.withFont(ScreenText.UI));
        if (!st.room.isBlank()) state = state.copy().append(ScreenText.ui(" · " + st.room));
        float s2 = Math.min(0.06f, 11.5f / Math.max(1, ScreenText.width(state)));
        ScreenText.draw(pose, out, DISPLAY, state, 7 - ScreenText.width(state) * s2 / 2, 10.45f, s2, st.on ? 0xFFFFC34D : 0xFF96969E, false);
        pose.popPose();
    }
}
