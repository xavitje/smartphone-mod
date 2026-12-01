package nl.smartphonemod.client.block;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import nl.smartphonemod.board.NoticeBoardBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws a whole notice board from its top-left block: a wooden frame around all blocks, a sheet of paper with a pin,
 * the text with checkboxes (sized to fit the board), and a progress bar when there is a checklist.
 */
public class NoticeBoardRenderer implements BlockEntityRenderer<NoticeBoardBlockEntity, NoticeBoardRenderer.State> {
    /** Paper colours, the same as the Notes app: yellow, pink, green, blue, purple. */
    public static final int[] PAPER = {0xFFFFE27A, 0xFFFFB3C7, 0xFFB8F0A6, 0xFFAEDCFF, 0xFFD7C2FF};

    public static class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        boolean master, empty;
        int w = 1, h = 1, paper;
        Layout layout;
    }

    /** Text laid out on the paper: {@code s} = board pixels per font unit; positions are in font units from the paper's top-left. */
    record Layout(float s, List<Item> items, int done, int total) {}

    record Item(FormattedCharSequence text, float x, float y, int color, int box) {} // box: -1 none, 0 empty, 1 ticked

    private static final Map<String, Layout> CACHE = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Layout> e) {
            return size() > 64;
        }
    };

    public NoticeBoardRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(NoticeBoardBlockEntity be, State state, float partialTicks, Vec3 cameraPosition,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress);
        state.facing = be.facing();
        state.master = be.isMaster();
        if (!state.master) return;
        state.w = be.boardWidth();
        state.h = be.boardHeight();
        state.empty = be.text().isBlank();
        state.paper = PAPER[Math.floorMod(be.color(), PAPER.length)];
        String key = state.w + "x" + state.h + "|" + be.text();
        state.layout = CACHE.computeIfAbsent(key, k -> layout(be.text(), paperW(state.w), paperH(state.w, state.h)));
    }

    private static float margin(int w) {
        return w == 1 ? 1.5f : 2.5f;
    }

    private static float paperW(int w) {
        return w * 16 - 2 * margin(w);
    }

    private static float paperH(int w, int h) {
        return h * 16 - 2 * margin(w) - 0.5f;
    }

    /** Wraps the text and picks the biggest text size (within limits) at which it fits on the paper. */
    static Layout layout(String text, float pw, float ph) {
        Font font = Minecraft.getInstance().font;
        String[] lines = text.split("\n", -1);
        int done = 0, total = 0;
        for (String l : lines) {
            String t = l.stripLeading();
            if (t.startsWith("[ ]") || t.startsWith("[]")) total++;
            else if (t.startsWith("[x]") || t.startsWith("[X]")) { total++; done++; }
        }
        float pad = 1.2f, footer = total > 0 ? 2.2f : 0;
        float maxS = Math.min(0.22f, 0.07f + 0.02f * Math.min(pw, ph) / 16f * 2), minS = 0.045f;
        Layout best = null;
        for (float s = maxS; s >= minS; s *= 0.9f) {
            int innerW = (int) ((pw - 2 * pad) / s);
            int maxY = (int) ((ph - 2 * pad - footer) / s);
            List<Item> items = new ArrayList<>();
            boolean fits = place(font, lines, innerW, maxY, items);
            best = new Layout(s, items, done, total);
            if (fits) break;
        }
        return best;
    }

    private static boolean place(Font font, String[] lines, int innerW, int maxY, List<Item> out) {
        int y = 0;
        boolean first = true;
        for (String line : lines) {
            int box = -1;
            String t = line.stripLeading();
            if (t.startsWith("[ ]") || t.startsWith("[]")) { box = 0; line = t.substring(t.startsWith("[ ]") ? 3 : 2).stripLeading(); }
            else if (t.startsWith("[x]") || t.startsWith("[X]")) { box = 1; line = t.substring(3).stripLeading(); }
            boolean title = first && box < 0 && !line.isBlank();
            Style style = Style.EMPTY.withFont(ScreenText.UI);
            if (title) style = style.withBold(true);
            if (box == 1) style = style.withStrikethrough(true);
            int indent = box >= 0 ? 10 : 0;
            List<FormattedCharSequence> parts = line.isEmpty() ? List.of(FormattedCharSequence.EMPTY)
                    : font.split(Component.literal(line).withStyle(style), Math.max(10, innerW - indent));
            int color = box == 1 ? 0xFF6B6B6B : 0xFF262626;
            boolean firstPart = true;
            for (FormattedCharSequence p : parts) {
                if (y + 9 > maxY) return false;
                out.add(new Item(p, indent, y, color, firstPart ? box : -1));
                firstPart = false;
                y += 10;
            }
            if (title) y += 3;
            first = false;
        }
        return true;
    }

    @Override
    public void submit(State st, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (!st.master || st.layout == null) return;
        int light = st.lightCoords;
        float W = st.w * 16, H = st.h * 16;
        pose.pushPose();
        ScreenText.face(pose, st.facing);
        // frame
        float f = st.w == 1 ? 0.8f : 1.1f;
        int wood = 0xFF6B4A2B, woodLight = 0xFF8A6238;
        rect(pose, out, 0, 0, W, f, woodLight, 0.01f, light);
        rect(pose, out, 0, H - f, W, H, wood, 0.01f, light);
        rect(pose, out, 0, 0, f, H, woodLight, 0.01f, light);
        rect(pose, out, W - f, 0, W, H, wood, 0.01f, light);
        if (st.empty) { // nothing written yet: just the cork in its frame
            pose.popPose();
            return;
        }
        // paper with a soft shadow and a pin
        float m = margin(st.w), px0 = m, py0 = m + 0.5f, px1 = W - m, py1 = H - m;
        rect(pose, out, px0 + 0.35f, py0 + 0.45f, px1 + 0.35f, py1 + 0.45f, 0x55000000, 0.02f, light);
        rect(pose, out, px0, py0, px1, py1, st.paper, 0.03f, light);
        float pinX = (px0 + px1) / 2, pin = st.w == 1 ? 0.6f : 0.9f;
        rect(pose, out, pinX - pin, py0 - pin * 0.6f, pinX + pin, py0 + pin * 1.4f, 0xFFC62828, 0.06f, light);
        rect(pose, out, pinX - pin * 0.5f, py0 - pin * 0.3f, pinX, py0 + pin * 0.3f, 0xFFFF8A80, 0.065f, light);
        // text
        Layout l = st.layout;
        float pad = 1.2f, tx = px0 + pad, ty = py0 + pad + (st.w == 1 ? 0.3f : 0.6f);
        for (Item it : l.items()) {
            if (it.box() >= 0) {
                float bx = tx + it.x() * l.s() - 9.5f * l.s(), by = ty + (it.y() + 1) * l.s(), bs = 7 * l.s();
                rect(pose, out, bx, by, bx + bs, by + bs, 0xFF3A3A3A, 0.04f, light);
                if (it.box() == 0) rect(pose, out, bx + l.s(), by + l.s(), bx + bs - l.s(), by + bs - l.s(), st.paper, 0.045f, light);
                else rect(pose, out, bx + 2 * l.s(), by + 2 * l.s(), bx + bs - 2 * l.s(), by + bs - 2 * l.s(), 0xFF2E7D32, 0.045f, light);
            }
            text(pose, out, it.text(), tx + it.x() * l.s(), ty + it.y() * l.s(), l.s(), it.color(), light);
        }
        // progress
        if (l.total() > 0) {
            float bh = 0.7f, by = py1 - pad - bh, bx0 = px0 + pad, bx1 = px1 - pad;
            float labelS = Math.min(0.12f, l.s());
            String label = l.done() + "/" + l.total();
            float lw = Minecraft.getInstance().font.width(label) * labelS;
            rect(pose, out, bx0, by, bx1 - lw - 1, by + bh, 0x33000000, 0.04f, light);
            float frac = (float) l.done() / l.total();
            rect(pose, out, bx0, by, bx0 + (bx1 - lw - 1 - bx0) * frac, by + bh, l.done() == l.total() ? 0xFF2E7D32 : 0xFF1565C0, 0.045f, light);
            text(pose, out, Component.literal(label).withStyle(Style.EMPTY.withFont(ScreenText.UI)).getVisualOrderText(),
                    bx1 - lw, by + bh / 2 - 4.5f * labelS, labelS, 0xFF262626, light);
        }
        pose.popPose();
    }

    /** Board-pixel position (x right, y down from the top-left block's top-left corner) at a small distance in front of the cork. */
    private static void at(PoseStack pose, float x, float y, float size, float depth) {
        pose.translate((16 - x) / 16f, (16 - y) / 16f, (15 - depth) / 16f);
        pose.rotate(Axis.YP.rotationDegrees(180));
        float s = size / 16f;
        pose.scale(s, -s, s);
    }

    private static void rect(PoseStack pose, SubmitNodeCollector out, float x0, float y0, float x1, float y1, int color, float depth, int light) {
        if (x1 <= x0 || y1 <= y0) return;
        pose.pushPose();
        at(pose, x0, y0, 1f / 8f, depth);
        out.submitTextBackground(pose, 0, 0, (x1 - x0) * 8f, (y1 - y0) * 8f, color, Font.DisplayMode.POLYGON_OFFSET, light);
        pose.popPose();
    }

    private static void text(PoseStack pose, SubmitNodeCollector out, FormattedCharSequence t, float x, float y, float size, int color, int light) {
        pose.pushPose();
        at(pose, x, y, size, 0.07f);
        out.submitText(pose, 0, 0, t, false, Font.DisplayMode.POLYGON_OFFSET, light, color, 0, 0);
        pose.popPose();
    }

    /** A big board's master may be off screen while the rest is visible. */
    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}
