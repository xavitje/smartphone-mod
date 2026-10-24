package nl.smartphonemod.client.block;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import nl.smartphonemod.SmartphoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;

/**
 * Text and flat shapes on a block's screen, in the mod's own sharp font (Figtree). Coordinates are in model pixels of
 * a north-facing block (as in the block model), seen from the front: {@code x} from the screen's left edge to the
 * right, {@code y} downward from the top. The caller has already rotated the pose for the block's facing.
 */
public final class ScreenText {
    private ScreenText() {}

    public static final FontDescription UI = new FontDescription.Resource(SmartphoneMod.id("ui"));
    public static final int FULL_BRIGHT = 15728880;

    public static Component ui(String s) {
        return Component.literal(s).withStyle(Style.EMPTY.withFont(UI));
    }

    public static int width(Component c) {
        return Minecraft.getInstance().font.width(c);
    }

    /** A screen whose left edge is at model x {@code left} (the side that is on your left when facing it), top at model y {@code top}, front at model z {@code z}. */
    public record Plane(float left, float top, float z) {
        /** Moves the pose so that (x, y) in screen pixels can be drawn with the given text height in model pixels. */
        void at(PoseStack pose, float x, float y, float pxPerFontUnit) {
            pose.translate((left - x) / 16f, (top - y) / 16f, (z - 0.06f) / 16f);
            pose.rotate(Axis.YP.rotationDegrees(180));
            float s = pxPerFontUnit / 16f;
            pose.scale(s, -s, s);
        }
    }

    /** Draws {@code text} with its top-left (or top-right when {@code right}) at screen pixel (x, y); {@code size} = model pixels per font unit. */
    public static void draw(PoseStack pose, SubmitNodeCollector out, Plane plane, Component text, float x, float y, float size, int color, boolean right) {
        pose.pushPose();
        float w = right ? width(text) * size : 0;
        plane.at(pose, x - w, y, size);
        out.submitText(pose, 0, 0, text.getVisualOrderText(), false, Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT, color, 0, 0);
        pose.popPose();
    }

    /** A filled rectangle (in screen pixels), drawn as a text background quad. */
    public static void rect(PoseStack pose, SubmitNodeCollector out, Plane plane, float x0, float y0, float x1, float y1, int color) {
        pose.pushPose();
        plane.at(pose, x0, y0, 1f / 8f);
        out.submitTextBackground(pose, 0, 0, (x1 - x0) * 8f, (y1 - y0) * 8f, color, Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT);
        pose.popPose();
    }

    /** Rotates the pose for a horizontal block facing (model is north-facing, like the blockstate's y rotation). */
    public static void face(PoseStack pose, net.minecraft.core.Direction facing) {
        pose.translate(0.5, 0, 0.5);
        pose.rotate(Axis.YP.rotationDegrees(-facing.toYRot() + 180));
        pose.translate(-0.5, 0, -0.5);
    }
}
