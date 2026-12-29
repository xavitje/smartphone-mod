package nl.smartphonemod.client.notes;

import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Arrange pinned notes: drag a note to move it, drag its corner (or scroll over it) to resize, × to unpin, click a
 * checkbox to tick it. Esc or "Done" goes back to the phone.
 */
public class NotesArrangeScreen extends Screen {
    private static final int HANDLE = 9;
    private final PhoneScreen back;
    private Notes.Note dragging;
    private boolean resizing;
    private double offX, offY;
    private final Map<Notes.Note, List<StickyNote.Box>> boxes = new HashMap<>();
    private int doneX, doneY, doneW = 70, doneH = 18;

    public NotesArrangeScreen(PhoneScreen back) {
        super(Component.translatable("smartphone.notes.arrange"));
        this.back = back;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        doneX = width / 2 - doneW / 2;
        doneY = height - doneH - 10;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY(); float a = g.partialTicks();
        g.fill(0, 0, width, height, 0x66000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY(); float a = g.partialTicks();
        PhoneFont.push();
        try {
            Component hint = Component.translatable("smartphone.notes.arrange_hint");
            int hw = font.width(hint) + 16;
            UiKit.roundRect(g, width / 2 - hw / 2, 8, hw, 16, 8, 0xCC1C1C1E);
            g.text(font, hint, width / 2 - hw / 2 + 8, 12, 0xFFFFFFFF, false);
            List<Notes.Note> list = Notes.pinned();
            if (list.isEmpty()) {
                Component none = Component.translatable("smartphone.notes.none_pinned");
                g.text(font, none, width / 2 - font.width(none) / 2, height / 2 - 4, 0xFFFFFFFF, true);
            }
            boxes.clear();
            Notes.Note hover = top(mouseX, mouseY);
            for (Notes.Note n : list) {
                StickyNote.Rect p = StickyNote.place(n, width, height);
                boxes.put(n, StickyNote.drawPinned(g, n, width, height, false, n == hover || n == dragging));
                // resize handle (bottom right) and unpin (top right)
                int hx = p.x() + p.w() - HANDLE, hy = p.y() + p.h() - HANDLE;
                g.fill(hx, hy, hx + HANDLE, hy + HANDLE, 0xAA000000);
                g.fill(hx + 2, hy + HANDLE - 3, hx + HANDLE - 2, hy + HANDLE - 2, 0xFFFFFFFF);
                g.fill(hx + HANDLE - 3, hy + 2, hx + HANDLE - 2, hy + HANDLE - 2, 0xFFFFFFFF);
                int cx = p.x() + p.w() - 6, cy = p.y() + 6;
                UiKit.circle(g, cx, cy, 5, 0xCC000000);
                g.text(font, "×", cx - font.width("×") / 2, cy - 4, 0xFFFFFFFF, false);
            }
            boolean overDone = mouseX >= doneX && mouseX < doneX + doneW && mouseY >= doneY && mouseY < doneY + doneH;
            UiKit.roundRect(g, doneX, doneY, doneW, doneH, 9, overDone ? 0xFF3395FF : UiKit.BLUE);
            Component done = Component.translatable("smartphone.notes.done");
            g.text(font, done, doneX + (doneW - font.width(done)) / 2, doneY + 5, 0xFFFFFFFF, false);
        } finally {
            PhoneFont.pop();
        }
    }

    /** The topmost pinned note under the mouse. */
    private Notes.Note top(double mx, double my) {
        List<Notes.Note> list = Notes.pinned();
        for (int i = list.size() - 1; i >= 0; i--) {
            Notes.Note n = list.get(i);
            if (StickyNote.place(n, width, height).contains(mx, my)) return n;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (mx >= doneX && mx < doneX + doneW && my >= doneY && my < doneY + doneH) {
            UiKit.click();
            onClose();
            return true;
        }
        Notes.Note n = top(mx, my);
        if (n == null) return true;
        StickyNote.Rect p = StickyNote.place(n, width, height);
        double lx = mx - p.x(), ly = my - p.y();
        if (lx >= p.w() - 11 && ly <= 11) { // ×
            UiKit.click();
            Notes.pin(n, false);
            return true;
        }
        double nx = lx / p.scale(), ny = ly / p.scale(); // note-local, unscaled
        for (StickyNote.Box b : boxes.getOrDefault(n, List.of())) {
            if (nx >= b.x() - 1 && nx <= b.x() + b.size() + 1 && ny >= b.y() - 1 && ny <= b.y() + b.size() + 1) {
                UiKit.click();
                StickyNote.toggleLine(n, b.line());
                return true;
            }
        }
        Notes.bringToFront(n);
        dragging = n;
        resizing = lx >= p.w() - HANDLE && ly >= p.h() - HANDLE;
        offX = resizing ? p.w() - lx : lx;
        offY = resizing ? p.h() - ly : ly;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null) return false;
        Notes.Note n = dragging;
        StickyNote.Rect p = StickyNote.place(n, width, height);
        float s = p.scale();
        if (resizing) {
            n.w = clamp((int) Math.round((event.x() - p.x() + offX) / s), Notes.MIN_W, Math.min(Notes.MAX_W, (int) ((width - p.x()) / s)));
            n.h = clamp((int) Math.round((event.y() - p.y() + offY) / s), Notes.MIN_H, Math.min(Notes.MAX_H, (int) ((height - p.y()) / s)));
        } else {
            n.x = (float) Math.max(0, Math.min(width - p.w(), event.x() - offX)) / width;
            n.y = (float) Math.max(0, Math.min(height - p.h(), event.y() - offY)) / height;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) Notes.save();
        dragging = null;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        Notes.Note n = top(mx, my);
        if (n == null || sy == 0) return false;
        float f = sy > 0 ? 1.1f : 1 / 1.1f;
        n.w = clamp(Math.round(n.w * f), Notes.MIN_W, Notes.MAX_W);
        n.h = clamp(Math.round(n.h * f), Notes.MIN_H, Notes.MAX_H);
        Notes.save();
        return true;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(Math.max(lo, hi), v));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        Notes.save();
        if (back != null) {
            back.setMinimized(false);
            minecraft.gui.setScreen(back);
        } else {
            minecraft.gui.setScreen(null);
        }
    }
}
