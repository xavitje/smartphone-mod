package nl.smartphonemod.client.block;

import nl.smartphonemod.board.NoticeBoardBlockEntity;
import nl.smartphonemod.client.notes.Notes;
import nl.smartphonemod.client.notes.StickyNote;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * A notice board up close: the board's paper, big. Click a checkbox to tick it; "Edit" to change the text, the paper
 * colour and (owner) the lock. Shows who edited it last. Follows changes others make while it is open.
 */
public class NoticeBoardScreen extends Screen {
    private final BlockPos pos;
    private boolean editing;
    private MultiLineEditBox box;
    private int editColor;
    private boolean editLocked;
    private int px, py, pw, ph;
    private List<StickyNote.Box> boxes = new ArrayList<>();
    private final List<int[]> buttons = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();

    public NoticeBoardScreen(BlockPos master) {
        super(Component.translatable("smartphone.board.title"));
        this.pos = master;
    }

    public static void open(BlockPos master) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        mc.gui.setScreen(new NoticeBoardScreen(master));
    }

    private NoticeBoardBlockEntity board() {
        return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof NoticeBoardBlockEntity be && be.isMaster() ? be : null;
    }

    private boolean canEdit(NoticeBoardBlockEntity be) {
        return !be.locked() || isOwner(be) || minecraft.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    private boolean isOwner(NoticeBoardBlockEntity be) {
        return be.owner() == null || minecraft.player.getUUID().equals(be.owner());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 40, 300);
        ph = Math.min(height - 70, 230);
        px = (width - pw) / 2;
        py = (height - ph) / 2 - 6;
        if (editing) makeBox(box != null ? box.getValue() : board() != null ? board().text() : "");
    }

    private void makeBox(String value) {
        if (box != null) removeWidget(box);
        box = MultiLineEditBox.builder()
                .setX(px + 8).setY(py + 10)
                .setShowBackground(false)
                .setShowDecorations(false)
                .setTextShadow(false)
                .setTextColor(0xFF262626)
                .setCursorColor(0xFF262626)
                .setPlaceholder(Component.translatable("smartphone.board.placeholder"))
                .build(font, pw - 16, ph - 18, Component.translatable("smartphone.board.title"));
        box.setCharacterLimit(NoticeBoardBlockEntity.MAX_LENGTH);
        box.setValue(value);
        addRenderableWidget(box);
        setFocused(box);
    }

    private void startEdit(NoticeBoardBlockEntity be) {
        editing = true;
        editColor = be.color();
        editLocked = be.locked();
        makeBox(be.text());
    }

    private void stopEdit(boolean save) {
        NoticeBoardBlockEntity be = board();
        if (save && be != null) ClientPlayNetworking.send(new C2S.BoardEdit(pos, box.getValue(), editColor, editLocked));
        editing = false;
        if (box != null) removeWidget(box);
        box = null;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY(); float a = g.partialTicks();
        g.fill(0, 0, width, height, 0x99000000);
    }

    @Override
    public void tick() {
        if (board() == null || minecraft.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)) > 20 * 20) onClose(); // broken or walked away
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY(); float a = g.partialTicks();
        NoticeBoardBlockEntity be = board();
        if (be == null) return;
        PhoneFont.push();
        try {
            buttons.clear();
            actions.clear();
            // title above the paper
            Component title = Component.translatable("smartphone.board.title").copy()
                    .append(Component.literal("  " + Component.translatable("smartphone.board.size", be.boardWidth(), be.boardHeight()).getString()).withColor(0xFFAEAEB2));
            g.text(font, title, px, py - 14, 0xFFFFFFFF, true);
            int paper = NoticeBoardRenderer.PAPER[Math.floorMod(editing ? editColor : be.color(), NoticeBoardRenderer.PAPER.length)];
            if (editing) {
                UiKit.roundRect(g, px + 2, py + 3, pw, ph, 3, 0x40000000);
                UiKit.roundRect(g, px, py, pw, ph, 3, paper);
                super.extractRenderState(g);
            } else {
                Notes.Note n = new Notes.Note();
                n.text = be.text().isBlank() ? "" : be.text();
                n.color = be.color();
                n.w = pw;
                n.h = ph;
                n.previewScale = 1f;
                boxes = StickyNote.draw(g, n, px, py, false, false);
                if (be.text().isBlank()) {
                    Component empty = Component.translatable("smartphone.board.empty");
                    g.text(font, empty, px + pw / 2 - font.width(empty) / 2, py + ph / 2 - 4, 0xFF6B6B6B, false);
                }
            }
            // line under the paper: who edited, lock
            int ly = py + ph + 6;
            String info;
            if (be.locked() && !isOwner(be)) info = Component.translatable("smartphone.board.locked_by", be.ownerName()).getString();
            else if (be.edited() > 0) info = Component.translatable("smartphone.board.edited", be.editor(), ago(be.edited())).getString();
            else info = "";
            g.text(font, info, px, ly + 4, 0xFFD1D1D6, true);
            // buttons on the right
            int bx = px + pw;
            if (editing) {
                bx = button(g, bx, ly, Component.translatable("smartphone.board.save"), UiKit.BLUE, mouseX, mouseY, () -> stopEdit(true));
                bx = button(g, bx - 4, ly, Component.translatable("smartphone.board.cancel"), 0xFF3A3A3C, mouseX, mouseY, () -> stopEdit(false));
                if (isOwner(be) || canEdit(be) && be.owner() == null) {
                    Component lock = Component.translatable(editLocked ? "smartphone.board.lock" : "smartphone.board.unlocked");
                    bx = button(g, bx - 4, ly, lock, editLocked ? 0xFFB3261E : 0xFF3A3A3C,
                            mouseX, mouseY, () -> editLocked = !editLocked);
                }
                // colours, to the left of the buttons
                int cx = bx - 10;
                for (int i = NoticeBoardRenderer.PAPER.length - 1; i >= 0; i--) {
                    int idx = i, x0 = cx - 12;
                    boolean sel = idx == editColor;
                    if (sel) UiKit.circle(g, x0 + 6, ly + 8, 7, 0xFFFFFFFF);
                    UiKit.circle(g, x0 + 6, ly + 8, 5, NoticeBoardRenderer.PAPER[idx]);
                    buttons.add(new int[]{x0, ly + 2, 12, 12});
                    actions.add(() -> editColor = idx);
                    cx -= 14;
                }
            } else {
                bx = button(g, bx, ly, Component.translatable("smartphone.board.done"), 0xFF3A3A3C, mouseX, mouseY, this::onClose);
                if (canEdit(be)) button(g, bx - 4, ly, Component.translatable("smartphone.board.edit"), UiKit.BLUE, mouseX, mouseY, () -> startEdit(be));
            }
        } finally {
            PhoneFont.pop();
        }
    }

    /** A button whose right edge is at {@code right}; returns its left edge. */
    private int button(GuiGraphicsExtractor g, int right, int y, Component label, int color, int mx, int my, Runnable action) {
        int w = font.width(label) + 16, x = right - w;
        boolean over = mx >= x && mx < right && my >= y && my < y + 16;
        UiKit.roundRect(g, x, y, w, 16, 8, over ? UiKit.shade(color, 1.15f) : color);
        g.text(font, label, x + 8, y + 4, 0xFFFFFFFF, false);
        buttons.add(new int[]{x, y, w, 16});
        actions.add(action);
        return x;
    }

    private static String ago(long t) {
        long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
        if (s < 60) return Component.translatable("smartphone.board.ago.now").getString();
        if (s < 3600) return Component.translatable("smartphone.board.ago.min", s / 60).getString();
        if (s < 86400) return Component.translatable("smartphone.board.ago.hour", s / 3600).getString();
        return Component.translatable("smartphone.board.ago.day", s / 86400).getString();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        for (int i = 0; i < buttons.size(); i++) {
            int[] b = buttons.get(i);
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                UiKit.click();
                actions.get(i).run();
                return true;
            }
        }
        NoticeBoardBlockEntity be = board();
        if (!editing && be != null && canEdit(be)) { // tick a checkbox (a bit of room around it, and its text line)
            for (StickyNote.Box b : boxes) {
                double bx = px + b.x(), by = py + b.y();
                if (mx >= bx - 2 && mx <= px + pw - 6 && my >= by - 2 && my <= by + b.size() + 2) {
                    UiKit.click();
                    ClientPlayNetworking.send(new C2S.BoardToggle(pos, b.line()));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (editing && event.key() == 256) { // Esc while editing: stop editing, keep the screen
            stopEdit(false);
            return true;
        }
        return super.keyPressed(event);
    }
}
