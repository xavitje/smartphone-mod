package nl.smartphonemod.client.worldmap;

import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.S2C;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The world map on the whole screen: dimension choice (admins), X/Z with "Go", a grid, right click to highlight a
 * biome, shift-click to teleport (admins). Esc or the button top right of the map goes back to the phone.
 */
public class WorldMapScreen extends Screen {
    private static final int BAR = 24, FOOT = 14;
    private final PhoneScreen back;
    private WorldMapWidget map;
    private EditBox xBox, zBox;
    /** Clickable pills drawn in the top bar: {x, y, w, h} and what they do. */
    private final List<int[]> pills = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();

    public WorldMapScreen(PhoneScreen back) {
        super(Component.translatable("smartphone.worldmap.title"));
        this.back = back;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        map = new WorldMapWidget(width, height - BAR - FOOT);
        map.setPosition(0, BAR);
        map.big = true;
        map.onExpand = this::onClose;
        addRenderableWidget(map);
        int bx = width - 8 - 14 - 6 - 46 - 4 - 22 - 4 - 50 - 4 - 50;
        xBox = new EditBox(font, bx, 5, 50, 14, Component.literal("X"));
        zBox = new EditBox(font, bx + 54, 5, 50, 14, Component.literal("Z"));
        for (EditBox b : new EditBox[]{xBox, zBox}) {
            b.setResponder(s -> { // numbers only
                String clean = s.replaceAll("(?<!^)-|[^0-9-]", "");
                if (!clean.equals(s)) b.setValue(clean);
            });
            b.setMaxLength(9);
            addRenderableWidget(b);
        }
        xBox.setHint(Component.literal("X").withColor(0xFF8E8E93));
        zBox.setHint(Component.literal("Z").withColor(0xFF8E8E93));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY(); float a = g.partialTicks();
        g.fill(0, 0, width, height, 0xFF000000);
        g.fill(0, 0, width, BAR, 0xFF111114); // bars behind the X/Z fields
        g.fill(0, height - FOOT, width, height, 0xFF111114);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY(); float a = g.partialTicks();
        PhoneFont.push();
        try {
            super.extractRenderState(g);
            pills.clear();
            actions.clear();
            // top bar
            g.text(font, title, 8, 8, 0xFFFFFFFF, false);
            int px = 8 + font.width(title) + 12;
            S2C.WorldMapInfo info = WorldTiles.info;
            String dim = WorldMapWidget.dimension();
            if (info != null && info.admin()) {
                List<String> dims = new ArrayList<>(info.dimensions());
                dims.sort(java.util.Comparator.comparingInt(WorldMapScreen::order));
                for (String d : dims) {
                    px = pill(g, px, dimName(d), d.equals(dim), mouseX, mouseY, () -> WorldMapWidget.setDimension(d)) + 4;
                }
            } else if (dim != null) {
                px = pill(g, px, dimName(dim), true, mouseX, mouseY, () -> {}) + 4;
            }
            // right side: [X][Z] Go  Grid
            int gx = zBox.getX() + zBox.getWidth() + 4;
            gx = pill(g, gx, Component.translatable("smartphone.worldmap.go").getString(), false, mouseX, mouseY, this::go) + 4;
            pill(g, gx, Component.translatable("smartphone.worldmap.grid").getString(), WorldMapWidget.grid, mouseX, mouseY,
                    () -> WorldMapWidget.grid = !WorldMapWidget.grid);
            // bottom line
            String hover = WorldMapWidget.hoverText;
            if (hover.isEmpty() && minecraft.player != null && WorldMapWidget.viewingHere())
                hover = "X " + minecraft.player.getBlockX() + "  Z " + minecraft.player.getBlockZ();
            g.text(font, hover, 8, height - FOOT + 3, 0xFFD1D1D6, false);
            String hint = Component.translatable(info != null && info.admin() ? "smartphone.worldmap.big_hint_admin" : "smartphone.worldmap.big_hint").getString();
            g.text(font, hint, width - 8 - font.width(hint), height - FOOT + 3, 0xFF8E8E93, false);
            if (WorldMapWidget.highlight != null) { // chip: which biome is highlighted, click to clear
                String chip = "▣ " + WorldMapWidget.biomeName(WorldMapWidget.highlight) + "  ×";
                int cw = font.width(chip) + 12, cx = width / 2 - cw / 2, cy = BAR + 6;
                boolean over = mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + 14;
                UiKit.roundRect(g, cx, cy, cw, 14, 7, over ? 0xF03A3A3C : 0xE01C1C1E);
                g.text(font, chip, cx + 6, cy + 3, 0xFFFFFFFF, false);
                pills.add(new int[]{cx, cy, cw, 14});
                actions.add(() -> WorldMapWidget.highlight = null);
            }
        } finally {
            PhoneFont.pop();
        }
    }

    private int pill(GuiGraphicsExtractor g, int x, String text, boolean on, int mx, int my, Runnable action) {
        int w = font.width(text) + 12, y = 5, h = 14;
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        UiKit.roundRect(g, x, y, w, h, 7, on ? UiKit.BLUE : (over ? 0xFF48484A : 0xFF2C2C2E));
        g.text(font, text, x + 6, y + 3, 0xFFFFFFFF, false);
        pills.add(new int[]{x, y, w, h});
        actions.add(action);
        return x + w;
    }

    private static int order(String d) {
        return switch (d) {
            case "minecraft:overworld" -> 0;
            case "minecraft:the_nether" -> 1;
            case "minecraft:the_end" -> 2;
            default -> 3;
        };
    }

    private static String dimName(String d) {
        String path = d.substring(d.indexOf(':') + 1);
        return Component.translatableWithFallback("smartphone.worldmap.dim." + path, path.replace('_', ' ')).getString();
    }

    private void go() {
        try {
            int x = Integer.parseInt(xBox.getValue().isEmpty() ? "0" : xBox.getValue());
            int z = Integer.parseInt(zBox.getValue().isEmpty() ? "0" : zBox.getValue());
            WorldMapWidget.goTo(x, z);
            setFocused(map);
        } catch (NumberFormatException ignored) {}
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (int i = 0; i < pills.size(); i++) {
            int[] p = pills.get(i);
            if (event.x() >= p[0] && event.x() < p[0] + p[2] && event.y() >= p[1] && event.y() < p[1] + p[3]) {
                UiKit.click();
                actions.get(i).run();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (WorldMapWidget.routeDrag(event, dx, dy)) return true;
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        WorldMapWidget.endDrag();
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if ((event.key() == 257 || event.key() == 335) && (xBox.isFocused() || zBox.isFocused())) { // Enter
            go();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (back != null) {
            back.setMinimized(false);
            minecraft.gui.setScreen(back);
        } else {
            WorldTiles.close(WorldMapWidget.dimension());
            minecraft.gui.setScreen(null);
        }
    }
}
