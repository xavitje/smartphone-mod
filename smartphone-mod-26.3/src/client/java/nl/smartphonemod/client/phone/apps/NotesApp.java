package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.notes.NotesArrangeScreen;
import nl.smartphonemod.client.notes.Notes;
import nl.smartphonemod.client.notes.StickyNote;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.ui.UiKit;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Notes: a wall of sticky notes. Tap one to edit it; pinned ones also show on your screen while you play. */
public class NotesApp extends PhoneApp {
    private static final int COLUMNS = 2, GAP = 6;

    @Override
    public String id() {
        return "notes";
    }

    @Override
    protected void build(LinearLayout col) {
        header(col, Component.translatable("smartphone.app.notes"),
                new UiKit.Button(40, 14, Component.translatable("smartphone.notes.new"), UiKit.Style.TINTED, UiKit.ORANGE, () -> {
                    Notes.Note n = Notes.create();
                    phone.open(new NoteEditApp(n.id, true));
                }));
        UiKit.ScrollList list = list("notes", GAP, true);
        col.addChild(list);
        List<UiKit.Row> rows = new ArrayList<>();
        List<Notes.Note> all = Notes.all();
        all.removeIf(n -> n.text.isBlank());
        if (all.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.notes.empty"), UiKit.TEXT_2));
        for (int i = 0; i < all.size(); i += COLUMNS) rows.add(gridRow(all.subList(i, Math.min(all.size(), i + COLUMNS))));
        list.rows(rows);
    }

    @Override
    protected void buildBottom(LinearLayout bottom) {
        if (Notes.pinned().isEmpty()) return;
        // How pinned notes look on screen: sticky notes or clean compact cards, and how big.
        var cfg = nl.smartphonemod.client.ClientConfig.get();
        bottom.addChild(new UiKit.Segmented(w, List.of(Component.translatable("smartphone.notes.style.sticky"),
                Component.translatable("smartphone.notes.style.clean")), cfg.notesStyle, i -> {
            cfg.notesStyle = i;
            nl.smartphonemod.client.ClientConfig.save();
            phone.refresh();
        }));
        LinearLayout size = LinearLayout.horizontal().spacing(4);
        int pct = Math.round(StickyNote.screenScale() * 100);
        size.addChild(new UiKit.Label(Component.translatable("smartphone.notes.size"), UiKit.TEXT_2, w - 2 * 20 - 40 - 12).scale(0.85f),
                s -> s.alignVerticallyMiddle());
        size.addChild(new UiKit.Button(20, 16, Component.literal("−"), UiKit.Style.GREY, UiKit.BLUE, () -> setScale(-0.1f)));
        size.addChild(new UiKit.Label(Component.literal(pct + "%"), UiKit.TEXT, 40).centered(), s -> s.alignVerticallyMiddle());
        size.addChild(new UiKit.Button(20, 16, Component.literal("+"), UiKit.Style.GREY, UiKit.BLUE, () -> setScale(0.1f)));
        bottom.addChild(size);
        bottom.addChild(new UiKit.Button(w, 18, Component.translatable("smartphone.notes.arrange"), UiKit.Style.FILLED, UiKit.BLUE, () -> {
            phone.setMinimized(true); // keep the phone as it is while arranging
            mc.gui.setScreen(new NotesArrangeScreen(phone));
        }));
    }

    private void setScale(float delta) {
        var cfg = nl.smartphonemod.client.ClientConfig.get();
        cfg.notesScale = Math.round(Math.max(0.5f, Math.min(1.5f, StickyNote.screenScale() + delta)) * 10) / 10f;
        nl.smartphonemod.client.ClientConfig.save();
        phone.refresh();
    }

    private UiKit.Row gridRow(List<Notes.Note> notes) {
        return new UiKit.Row() {
            private int cell(int width) {
                return (width - (COLUMNS - 1) * GAP) / COLUMNS;
            }

            public int height(int width) {
                return (int) (cell(width) * 0.85f) + 4;
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                int c = cell(width), ch = (int) (c * 0.85f);
                for (int i = 0; i < notes.size(); i++) {
                    Notes.Note real = notes.get(i);
                    Notes.Note preview = new Notes.Note();
                    preview.text = real.text;
                    preview.color = real.color;
                    preview.tilt = real.tilt * 0.6f;
                    preview.w = c;
                    preview.h = ch;
                    preview.previewScale = 0.72f;
                    int px = x + i * (c + GAP);
                    boolean over = hovered && mx >= px - x && mx < px - x + c;
                    StickyNote.draw(g, preview, px, y + 4, true, over);
                    if (real.pinned) { // a red pin on the tape
                        UiKit.circle(g, px + c / 2, y + 4, 3, 0xFFE53935);
                        UiKit.circle(g, px + c / 2 - 1, y + 3, 1, 0xFFFF8A80);
                    }
                }
            }

            public boolean clickable() {
                return true;
            }

            public void click(int mx, int my, int width) {
                int i = mx / (cell(width) + GAP);
                if (i >= 0 && i < notes.size()) phone.open(new NoteEditApp(notes.get(i).id, false));
            }
        };
    }
}
