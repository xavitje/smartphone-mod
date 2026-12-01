package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.notes.Notes;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.ui.UiKit;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

/** Writing one note: the text (first line = title, "[ ]" = checkbox), its colour, pin to screen, delete. */
public class NoteEditApp extends PhoneApp {
    private final long noteId;
    private final boolean fresh;
    private MultiLineEditBox box;
    private boolean confirmDelete;
    /** Reading (tap a checkbox to tick it) or writing. New and empty notes open for writing. */
    private boolean editing;
    private java.util.List<nl.smartphonemod.client.notes.StickyNote.Box> boxes = java.util.List.of();

    public NoteEditApp(long noteId, boolean fresh) {
        this.noteId = noteId;
        this.fresh = fresh;
        Notes.Note n = Notes.get(noteId);
        this.editing = fresh || n == null || n.text.isBlank();
    }

    @Override
    public String id() {
        return "notes";
    }

    @Override
    public java.util.function.Supplier<PhoneApp> reopener() {
        return () -> Notes.get(noteId) == null ? null : new NoteEditApp(noteId, false);
    }

    private Notes.Note note() {
        return Notes.get(noteId);
    }

    @Override
    protected void build(LinearLayout col) {
        Notes.Note n = note();
        UiKit.Button toggle = new UiKit.Button(46, 14, Component.translatable(editing ? "smartphone.notes.done" : "smartphone.board.edit"),
                UiKit.Style.PLAIN, UiKit.BLUE, () -> {
            editing = !editing;
            if (!editing) Notes.save();
            phone.refresh();
        });
        header(col, Component.translatable("smartphone.notes.note"), n == null || n.text.isBlank() && editing ? null : toggle);
        if (n == null) return;
        int editH = Math.max(60, h - 22 - 30 - 26 - 16);
        box = null;
        if (!editing) {
            col.addChild(readView(editH));
        } else {
        box = MultiLineEditBox.builder()
                .setShowBackground(false)
                .setShowDecorations(false)
                .setTextShadow(false)
                .setTextColor(0xFF262626)
                .setCursorColor(0xFF262626)
                .setPlaceholder(Component.translatable("smartphone.notes.placeholder"))
                .build(UiKit.font(), w, editH, Component.translatable("smartphone.notes.note"));
        box.setCharacterLimit(Notes.MAX_LENGTH);
        box.setValue(n.text);
        box.setValueListener(v -> {
            Notes.Note nn = note();
            if (nn == null) return;
            nn.text = v;
            Notes.touch(nn);
        });
        col.addChild(box);
        MultiLineEditBox focus = box;
        phone.afterLayout(() -> phone.setFocused(focus));
        }

        // colours
        LinearLayout colors = LinearLayout.horizontal().spacing(6);
        for (int i = 0; i < Notes.COLORS.length; i++) {
            int idx = i;
            colors.addChild(new UiKit.Canvas(18, 18, (g, x, y, cw, ch, hov, mx, my) -> {
                Notes.Note cur = note();
                boolean sel = cur != null && Math.floorMod(cur.color, Notes.COLORS.length) == idx;
                if (sel) UiKit.circle(g, x + 9, y + 9, 9, UiKit.TEXT);
                UiKit.circle(g, x + 9, y + 9, sel ? 7 : (hov ? 8 : 7), Notes.COLORS[idx]);
            }).onClick(() -> {
                Notes.Note cur = note();
                if (cur == null) return;
                cur.color = idx;
                Notes.save();
                phone.refresh();
            }));
        }
        col.addChild(colors, s -> s.paddingTop(4));

        LinearLayout actions = LinearLayout.horizontal().spacing(4);
        int bw = (w - 4) / 2;
        actions.addChild(new UiKit.Button(bw, 18, Component.translatable(n.pinned ? "smartphone.notes.unpin" : "smartphone.notes.pin"),
                n.pinned ? UiKit.Style.TINTED : UiKit.Style.FILLED, UiKit.BLUE, () -> {
            Notes.Note cur = note();
            if (cur == null) return;
            Notes.pin(cur, !cur.pinned);
            phone.refresh();
        }));
        actions.addChild(new UiKit.Button(bw, 18, Component.translatable(confirmDelete ? "smartphone.photos.delete_confirm" : "smartphone.photos.delete"),
                confirmDelete ? UiKit.Style.FILLED : UiKit.Style.TINTED, UiKit.RED, () -> {
            if (!confirmDelete) {
                confirmDelete = true;
                phone.refresh();
                return;
            }
            Notes.Note cur = note();
            if (cur != null) Notes.delete(cur);
            phone.back();
        }));
        col.addChild(actions);
    }

    /** The note as it looks, big: tap a checkbox to tick it, tap anywhere else to start writing. */
    private UiKit.Canvas readView(int height) {
        return new UiKit.Canvas(w, height, (g, x, y, cw, ch, hov, mx, my) -> {
            Notes.Note cur = note();
            if (cur == null) return;
            Notes.Note view = new Notes.Note();
            view.text = cur.text;
            view.color = cur.color;
            view.w = cw;
            view.h = ch;
            view.previewScale = 1f;
            boxes = nl.smartphonemod.client.notes.StickyNote.draw(g, view, x, y, false, false);
        }) {
            {
                this.active = true;
            }

            @Override
            public void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
                Notes.Note cur = note();
                if (cur == null) return;
                double lx = event.x() - getX(), ly = event.y() - getY();
                for (var b : boxes) { // the checkbox, or the rest of its line
                    if (ly >= b.y() - 2 && ly <= b.y() + b.size() + 2 && lx >= b.x() - 3) {
                        UiKit.click();
                        nl.smartphonemod.client.notes.StickyNote.toggleLine(cur, b.line());
                        return;
                    }
                }
                editing = true;
                phone.refresh();
            }
        };
    }

    /** The paper behind the text box, in the note's colour. */
    @Override
    protected void underlay(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Notes.Note n = note();
        if (box == null || n == null) return;
        UiKit.roundRect(g, box.getX() - 2, box.getY() - 2, box.getWidth() + 4, box.getHeight() + 4, 6, n.argb());
        g.fill(box.getX() + box.getWidth() / 2 - 16, box.getY() - 5, box.getX() + box.getWidth() / 2 + 16, box.getY() + 3, 0x88FFFFFF);
    }

    @Override
    protected void close() {
        Notes.Note n = note();
        if (n == null) return;
        if (n.text.isBlank() && !n.pinned) Notes.delete(n); // an empty note isn't worth keeping
        else Notes.save();
    }
}
