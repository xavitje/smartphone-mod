package nl.smartphonemod.client.notes;

import nl.smartphonemod.client.ClientConfig;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws a note. Two looks for notes pinned on screen (Notes app setting): a sticky note (coloured paper, shadow, tape,
 * a slight tilt, text that grows with the note) or a clean compact card (dark, see-through, small text, only as tall as
 * its text). On top of that, all pinned notes are scaled by the "size on screen" setting.
 * Lines starting with "[ ]" or "[x]" become checkboxes.
 */
public final class StickyNote {
    private StickyNote() {}

    /** A checkbox drawn on a note, in note-local (unscaled) coordinates, for clicks in the arrange screen. */
    public record Box(int line, float x, float y, float size) {}

    /** Where a pinned note is on screen: position and size in screen pixels (after the size setting). */
    public record Rect(int x, int y, int w, int h, float scale) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public static boolean clean() {
        return ClientConfig.get().notesStyle == 1;
    }

    public static float screenScale() {
        return Math.max(0.5f, Math.min(1.5f, ClientConfig.get().notesScale));
    }

    public static float textScale(Notes.Note n) {
        if (n.previewScale > 0) return n.previewScale;
        if (clean()) return 0.75f;
        return Math.max(0.55f, Math.min(1.6f, n.w / 120f));
    }

    /** Height of a pinned note in the current look, unscaled (a clean card is only as tall as its text). */
    public static int height(Notes.Note n) {
        if (!clean()) return n.h;
        return Math.min(n.h, Math.max(16, layout(null, n, 5, textScale(n), 0, 0, 0, null) + 8));
    }

    /** Position and size of a pinned note on a screen of the given size (kept fully on screen). */
    public static Rect place(Notes.Note n, int sw, int sh) {
        float s = screenScale();
        int w = Math.round(n.w * s), h = Math.round(height(n) * s);
        int x = Math.round(n.x * sw), y = Math.round(n.y * sh);
        x = Math.max(0, Math.min(sw - w, x));
        y = Math.max(0, Math.min(sh - h, y));
        return new Rect(x, y, w, h, s);
    }

    /** Draws a pinned note where {@link #place} puts it, in the chosen look and size. Returns its checkboxes. */
    public static List<Box> drawPinned(GuiGraphicsExtractor g, Notes.Note n, int sw, int sh, boolean tilt, boolean highlight) {
        Rect r = place(n, sw, sh);
        g.pose().pushMatrix();
        g.pose().translate(r.x(), r.y());
        g.pose().scale(r.scale(), r.scale());
        List<Box> boxes = clean() ? drawClean(g, n, highlight) : draw(g, n, 0, 0, tilt, highlight);
        g.pose().popMatrix();
        return boxes;
    }

    /** The compact look: dark see-through card, a dot in the note's colour, light text. */
    private static List<Box> drawClean(GuiGraphicsExtractor g, Notes.Note n, boolean highlight) {
        int w = n.w, h = height(n);
        UiKit.roundRect(g, 0, 0, w, h, 5, 0xC0121316);
        if (highlight) outline(g, w, h, 0xFFFFFFFF);
        UiKit.circle(g, 6, 7, 2, n.argb());
        List<Box> boxes = new ArrayList<>();
        g.enableScissor(0, 0, w, h);
        layout(g, n, 5, textScale(n), 0xFFEDEDF0, 0xFF8E8E93, 0xFFEDEDF0, boxes);
        g.disableScissor();
        return boxes;
    }

    /** The sticky-note look at (x, y), unscaled. Also used for the previews in the Notes app. */
    public static List<Box> draw(GuiGraphicsExtractor g, Notes.Note n, int x, int y, boolean tilt, boolean highlight) {
        int w = n.w, h = n.h, paper = n.argb();
        g.pose().pushMatrix();
        g.pose().translate(x + w / 2f, y + h / 2f);
        if (tilt) g.pose().rotate((float) Math.toRadians(n.tilt));
        g.pose().translate(-w / 2f, -h / 2f);
        UiKit.roundRect(g, 2, 3, w, h, 3, 0x40000000); // shadow
        UiKit.roundRect(g, 0, 0, w, h, 3, paper);
        g.fill(0, h - 4, w, h - 1, UiKit.shade(paper, 0.93f)); // fold
        if (highlight) outline(g, w, h, 0xFFFFFFFF);
        int tw = Math.max(18, w / 3);
        g.fill(w / 2 - tw / 2, -4, w / 2 + tw / 2, 5, 0x88FFFFFF); // tape
        List<Box> boxes = new ArrayList<>();
        layout(g, n, 6, textScale(n), 0xFF262626, 0xFF6B6B6B, 0xFF3A3A3A, boxes);
        g.pose().popMatrix();
        return boxes;
    }

    private static void outline(GuiGraphicsExtractor g, int w, int h, int c) {
        g.fill(-1, -1, w + 1, 0, c);
        g.fill(-1, h, w + 1, h + 1, c);
        g.fill(-1, 0, 0, h, c);
        g.fill(w, 0, w + 1, h, c);
    }

    /**
     * Lays out (and with {@code g} != null draws) the note's text inside the note, starting {@code pad} from the edges.
     * Returns the height used, in note pixels. In the clean look the title leaves room for the colour dot.
     */
    private static int layout(GuiGraphicsExtractor g, Notes.Note n, int pad, float s, int text, int done, int boxColor, List<Box> boxes) {
        Font font = Minecraft.getInstance().font;
        boolean clean = clean() && n.previewScale <= 0;
        int innerW = (int) ((n.w - 2 * pad) / s);
        int maxY = (int) ((n.h - pad - 3) / s);
        if (g != null) {
            g.pose().pushMatrix();
            g.pose().translate(pad, pad + (clean ? 0 : 2));
            g.pose().scale(s, s);
        }
        int ty = 0;
        String[] lines = n.text.split("\n", -1);
        boolean first = true;
        PhoneFont.push();
        try {
            outer:
            for (int li = 0; li < lines.length; li++) {
                String line = lines[li];
                Boolean checked = null;
                String t = line.stripLeading();
                if (t.startsWith("[ ]") || t.startsWith("[]")) {
                    checked = false;
                    line = t.substring(t.startsWith("[ ]") ? 3 : 2).stripLeading();
                } else if (t.startsWith("[x]") || t.startsWith("[X]")) {
                    checked = true;
                    line = t.substring(3).stripLeading();
                }
                boolean title = first && checked == null && !line.isBlank();
                int indent = checked != null ? 10 : (title && clean ? 6 : 0);
                if (clean && line.isBlank() && first) continue;
                Component c = Component.literal(line);
                if (title) c = PhoneFont.bold(c);
                if (checked == Boolean.TRUE) c = c.copy().withStyle(st -> st.withStrikethrough(true));
                List<FormattedCharSequence> wrapped = line.isEmpty() ? List.of(FormattedCharSequence.EMPTY)
                        : font.split(c, Math.max(10, innerW - indent));
                if (ty + 9 > maxY) break;
                if (checked != null && g != null) {
                    int by = ty + 1;
                    g.fill(0, by, 7, by + 7, boxColor);
                    if (!checked) g.fill(1, by + 1, 6, by + 6, clean ? 0xFF121316 : n.argb());
                    else {
                        int tick = clean ? 0xFF121316 : 0xFFFFFFFF;
                        g.fill(1, by + 3, 2, by + 4, tick);
                        g.fill(2, by + 4, 3, by + 5, tick);
                        g.fill(3, by + 3, 4, by + 4, tick);
                        g.fill(4, by + 2, 5, by + 3, tick);
                        g.fill(5, by + 1, 6, by + 2, tick);
                    }
                    if (boxes != null) boxes.add(new Box(li, pad, pad + (clean ? 0 : 2) + by * s, 7 * s));
                }
                for (FormattedCharSequence part : wrapped) {
                    if (ty + 9 > maxY) break outer;
                    if (g != null) g.text(font, part, indent, ty, checked == Boolean.TRUE ? done : text, false);
                    ty += clean ? 9 : 10;
                }
                if (title) ty += clean ? 1 : 2;
                first = false;
            }
        } finally {
            PhoneFont.pop();
        }
        if (g != null) g.pose().popMatrix();
        return (int) Math.ceil(ty * s);
    }

    /** Toggles "[ ]" / "[x]" on line {@code index} of the note. */
    public static void toggleLine(Notes.Note n, int index) {
        String[] lines = n.text.split("\n", -1);
        if (index < 0 || index >= lines.length) return;
        String l = lines[index], lead = l.substring(0, l.length() - l.stripLeading().length()), t = l.stripLeading();
        if (t.startsWith("[ ]")) t = "[x]" + t.substring(3);
        else if (t.startsWith("[]")) t = "[x]" + t.substring(2);
        else if (t.startsWith("[x]") || t.startsWith("[X]")) t = "[ ]" + t.substring(3);
        lines[index] = lead + t;
        n.text = String.join("\n", lines);
        Notes.touch(n);
        Notes.save();
    }
}
