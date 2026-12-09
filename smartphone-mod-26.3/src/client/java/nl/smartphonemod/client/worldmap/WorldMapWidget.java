package nl.smartphonemod.client.worldmap;

import nl.smartphonemod.client.DynamicTexture;
import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.S2C;
import nl.smartphonemod.worldmap.Tile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.List;

/**
 * The World tab: a zoomed-out biome map like Chunkbase. Drag to pan, scroll to zoom (smoothly between the three tile
 * levels), ◎ to jump back to yourself. Hatched = outside your range. Players and waypoints are drawn on top.
 */
public class WorldMapWidget extends AbstractWidget {
    /** Blocks per screen pixel: 1 (close) .. {@link #MAX_SCALE} (far). Kept while the game runs. */
    private static final double MAX_SCALE = 64, STRUCTURES_UNTIL = 48;
    private static double scale = 8;
    private static double centerX = Double.NaN, centerZ;
    private static boolean follow = true;
    /** What is under the mouse, for the line below the map. */
    public static String hoverText = "";

    private double dragX, dragZ;
    /** Phase C: another dimension (admins), a grid, one biome highlighted, and the big-screen button. */
    private static String viewDim;
    public static boolean grid;
    public static String highlight;
    /** Opens the full-screen map (phone) or goes back to the phone (full screen). */
    public Runnable onExpand;
    public boolean big;
    /** Filter panel open, its scroll position, and the structure whose card is shown. */
    private static boolean panelOpen;
    private int panelScroll;
    private static S2C.StructureEntry selected;
    /** Icons drawn last frame (screen x, y), for clicks. */
    private final List<Object[]> icons = new ArrayList<>();
    private List<Object[]> panelRows = new ArrayList<>();
    private int[] panelBox, cardBox, navBtn, wpBtn, checkBtn, tpBtn;

    public WorldMapWidget(int width, int height) {
        super(0, 0, width, height, Component.empty());
        var p = Minecraft.getInstance().player;
        if (p != null && (Double.isNaN(centerX) || follow)) {
            centerX = p.getX();
            centerZ = p.getZ();
        }
    }

    public void resize(int w, int h) {
        this.width = w;
        this.height = h;
    }

    private static int level() {
        // the tile level whose pixels are closest to what is on screen
        double l = Math.log(scale / 4.0) / Math.log(4);
        return Math.clamp((int) Math.round(l), 0, Tile.MAX_ZOOM);
    }

    public static String dimension() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        String here = mc.level.dimension().identifier().toString();
        S2C.WorldMapInfo info = WorldTiles.info;
        if (viewDim != null && !viewDim.equals(here) && info != null && info.admin() && info.dimensions().contains(viewDim)) return viewDim;
        return here;
    }

    /** True while you look at the dimension you are in. */
    public static boolean viewingHere() {
        var mc = Minecraft.getInstance();
        return mc.level != null && mc.level.dimension().identifier().toString().equals(dimension());
    }

    /** Switch dimension (admins). Nether and overworld coordinates are converted (1 : 8). */
    public static void setDimension(String dim) {
        String old = dimension();
        if (dim.equals(old)) return;
        double f = factor(old) / factor(dim);
        if (!Double.isNaN(centerX)) {
            centerX *= f;
            centerZ *= f;
        }
        viewDim = dim;
        follow = viewingHere();
        selected = null;
        highlight = null;
    }

    private static double factor(String dim) {
        return dim != null && dim.endsWith("the_nether") ? 8 : 1;
    }

    /** Centre the map on a spot (the X/Z "Go" field). */
    public static void goTo(double x, double z) {
        follow = false;
        centerX = x;
        centerZ = z;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY(); float a = g.partialTicks();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        String dim = dimension();
        boolean here = viewingHere();
        if (!here) follow = false;
        if (follow) {
            centerX = mc.player.getX();
            centerZ = mc.player.getZ();
        }
        int x = getX(), y = getY(), w = width, h = height;
        g.enableScissor(x, y, x + w, y + h);
        hatch(g, x, y, w, h);

        int lvl = level(), span = Tile.span(lvl);
        double left = centerX - w / 2.0 * scale, top = centerZ - h / 2.0 * scale;
        int tx0 = Math.floorDiv((int) Math.floor(left), span), tx1 = Math.floorDiv((int) Math.floor(left + w * scale), span);
        int tz0 = Math.floorDiv((int) Math.floor(top), span), tz1 = Math.floorDiv((int) Math.floor(top + h * scale), span);
        List<long[]> wanted = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                double sx = x + (tx * (double) span - left) / scale, sz = y + (tz * (double) span - top) / scale;
                double size = span / scale;
                WorldTiles.Entry e = WorldTiles.get(dim, lvl, tx, tz);
                if (e != null) {
                    blitTile(g, e, sx, sz, size);
                } else {
                    // a coarser tile as a stand-in while this one loads
                    boolean drawn = false;
                    for (int up = lvl + 1; up <= Tile.MAX_ZOOM && !drawn; up++) {
                        int upSpan = Tile.span(up), utx = Math.floorDiv(tx * span, upSpan), utz = Math.floorDiv(tz * span, upSpan);
                        WorldTiles.Entry c = WorldTiles.get(dim, up, utx, utz);
                        if (c != null) {
                            g.enableScissor(Math.max(x, (int) sx), Math.max(y, (int) sz), Math.min(x + w, (int) Math.ceil(sx + size)), Math.min(y + h, (int) Math.ceil(sz + size)));
                            double us = upSpan / scale;
                            blitTile(g, c, x + (utx * (double) upSpan - left) / scale, y + (utz * (double) upSpan - top) / scale, us);
                            g.disableScissor();
                            g.enableScissor(x, y, x + w, y + h);
                            drawn = true;
                        }
                    }
                    if (!drawn && WorldTiles.pending(dim, lvl, tx, tz)) { // soft shimmer while it loads
                        int alpha = 0x18 + (int) (0x14 * (0.5 + 0.5 * Math.sin((now + (tx * 7 + tz * 13) * 90) / 260.0)));
                        g.fill((int) sx, (int) sz, (int) Math.ceil(sx + size), (int) Math.ceil(sz + size), (alpha << 24) | 0xFFFFFF);
                    }
                }
                double cx = tx * (double) span + span / 2.0 - centerX, cz = tz * (double) span + span / 2.0 - centerZ;
                wanted.add(new long[]{tx, tz, (long) (cx * cx + cz * cz)});
            }
        }
        if (highlight != null) { // dim everything but the chosen biome
            for (int tz = tz0; tz <= tz1; tz++)
                for (int tx = tx0; tx <= tx1; tx++) {
                    WorldTiles.Entry e = WorldTiles.get(dim, lvl, tx, tz);
                    if (e == null) continue;
                    blitTex(g, WorldTiles.highlightTexture(e, highlight), x + (tx * (double) span - left) / scale, y + (tz * (double) span - top) / scale, span / scale);
                }
        }
        if (grid) drawGrid(g, left, top);
        wanted.sort((p, q) -> Long.compare(p[2], q[2]));
        WorldTiles.want(dim, lvl, wanted, mc.player.getX(), mc.player.getZ());

        S2C.WorldMapInfo info = WorldTiles.info;
        // your range (players only)
        if (info != null && !info.admin() && here) {
            double r = info.radius() / scale;
            int pcx = (int) Math.round(x + (mc.player.getX() - left) / scale), pcz = (int) Math.round(y + (mc.player.getZ() - top) / scale);
            int steps = (int) Math.clamp(r * 0.8, 24, 180);
            for (int i = 0; i < steps; i++) {
                double an = i * Math.PI * 2 / steps;
                int px = pcx + (int) Math.round(Math.cos(an) * r), pz = pcz + (int) Math.round(Math.sin(an) * r);
                g.fill(px, pz, px + 1, pz + 1, 0xCCFFFFFF);
            }
        }
        if (scale > MAX_SCALE) scale = MAX_SCALE; // from an older, wider zoom
        if (scale <= STRUCTURES_UNTIL) { // very far out: biomes only (thousands of icons say nothing and cost a lot)
            WorldStructures.want(dim, (int) left, (int) top, (int) (left + w * scale), (int) (top + h * scale), mc.player.getX(), mc.player.getZ());
            drawStructures(g, dim, left, top, mouseX, mouseY);
        } else {
            icons.clear();
        }
        overlays(g, mc, dim, left, top, here);
        // scale bar and the "back to me" button
        scaleBar(g, x + 6, y + h - 10);
        int bx = x + w - 18, by = y + 4;
        boolean overBtn = mouseX >= bx && mouseX < bx + 14 && mouseY >= by && mouseY < by + 14;
        UiKit.circle(g, bx + 7, by + 7, 7, follow ? 0xEE0A84FF : (overBtn ? 0xEE3A3A3C : 0xCC1C1C1E));
        UiKit.circle(g, bx + 7, by + 7, 3, 0xFFFFFFFF);
        UiKit.circle(g, bx + 7, by + 7, 1, follow ? 0xFF0A84FF : 0xFF1C1C1E);
        // big screen button (left of ◎)
        int ex = x + w - 36, ey = y + 4;
        boolean overExp = onExpand != null && mouseX >= ex && mouseX < ex + 14 && mouseY >= ey && mouseY < ey + 14;
        if (onExpand != null) {
            UiKit.circle(g, ex + 7, ey + 7, 7, overExp ? 0xEE3A3A3C : 0xCC1C1C1E);
            if (big) { // arrows inwards
                g.fill(ex + 3, ey + 6, ex + 7, ey + 7, 0xFFFFFFFF); g.fill(ex + 6, ey + 3, ex + 7, ey + 7, 0xFFFFFFFF);
                g.fill(ex + 8, ey + 8, ex + 12, ey + 9, 0xFFFFFFFF); g.fill(ex + 8, ey + 8, ex + 9, ey + 12, 0xFFFFFFFF);
            } else { // arrows outwards
                g.fill(ex + 3, ey + 3, ex + 7, ey + 4, 0xFFFFFFFF); g.fill(ex + 3, ey + 3, ex + 4, ey + 7, 0xFFFFFFFF);
                g.fill(ex + 8, ey + 11, ex + 12, ey + 12, 0xFFFFFFFF); g.fill(ex + 11, ey + 8, ex + 12, ey + 12, 0xFFFFFFFF);
            }
        }
        overBtn |= overExp;
        // filter button (top left)
        int fx = x + 4, fy = y + 4;
        boolean overFilter = mouseX >= fx && mouseX < fx + 14 && mouseY >= fy && mouseY < fy + 14;
        UiKit.circle(g, fx + 7, fy + 7, 7, panelOpen ? 0xEE0A84FF : (overFilter ? 0xEE3A3A3C : 0xCC1C1C1E));
        for (int i = 0; i < 3; i++) g.fill(fx + 4, fy + 4 + i * 3, fx + 10, fy + 5 + i * 3, 0xFFFFFFFF);
        cardBox = null;
        if (selected != null) drawCard(g, mc, mouseX, mouseY);
        panelBox = null;
        if (panelOpen) drawPanel(g, dim, left, top, mouseX, mouseY);
        g.disableScissor();
        overBtn |= overFilter || inside(panelBox, mouseX, mouseY) || inside(cardBox, mouseX, mouseY);

        // what is under the mouse
        if (isHovered() && !overBtn) {
            double bxw = left + (mouseX - x) * scale, bzw = top + (mouseY - y) * scale;
            String biome = biomeAt(dim, lvl, bxw, bzw);
            String coords = "X " + (int) Math.floor(bxw) + "  Z " + (int) Math.floor(bzw);
            hoverText = biome == null ? coords + "  ·  " + Component.translatable("smartphone.worldmap.outside",
                    info == null ? 0 : info.radius()).getString() : coords + "  ·  " + biomeName(biome);
        } else {
            hoverText = "";
        }
    }

    private static boolean inside(int[] b, double mx, double my) {
        return b != null && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
    }

    /** One structure icon: a coloured disc with a letter; lighter while only "possible". */
    public static void icon(GuiGraphicsExtractor g, String type, int cx, int cy, boolean confirmed, boolean highlight) {
        icon(g, type, cx, cy, confirmed, highlight, confirmed);
    }

    /** A smooth white disc, tinted per icon: one textured quad instead of a stack of fills per circle. */
    private static net.minecraft.resources.Identifier disc;

    private static net.minecraft.resources.Identifier disc() {
        if (disc == null) {
            int n = 32;
            var img = new com.mojang.blaze3d.platform.NativeImage(n, n, false);
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++) {
                    double d = Math.hypot(x + 0.5 - n / 2.0, y + 0.5 - n / 2.0);
                    int a = (int) Math.round(Math.clamp(n / 2.0 - d, 0, 1) * 255);
                    img.setPixel(x, y, (a << 24) | 0xFFFFFF);
                }
            disc = nl.smartphonemod.SmartphoneMod.id("dynamic/worldmap_disc");
            (new nl.smartphonemod.client.DynamicTexture(() -> "World map disc", img)).register(disc);
        }
        return disc;
    }

    private static void disc(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
        g.blit(GuiPipeline.TEXTURED, disc(), cx - r, cy - r, 0, 0, 2 * r, 2 * r, 32, 32, 32, 32, color);
    }

    public static void icon(GuiGraphicsExtractor g, String type, int cx, int cy, boolean confirmed, boolean highlight, boolean badge) {
        var look = nl.smartphonemod.worldmap.StructureTypes.look(nl.smartphonemod.worldmap.StructureTypes.family(type));
        int color = confirmed ? look.color() : (look.color() & 0x00FFFFFF) | 0xAA000000;
        disc(g, cx, cy, highlight ? 7 : 6, highlight ? 0xFFFFFFFF : 0xE0101014);
        disc(g, cx, cy, 5, color);
        int light = ((look.color() >> 16 & 0xFF) * 3 + (look.color() >> 8 & 0xFF) * 6 + (look.color() & 0xFF)) / 10;
        int tc = light > 170 ? 0xFF1C1C1E : 0xFFFFFFFF;
        g.pose().pushMatrix();
        g.pose().translate(cx, cy - 2.5f);
        g.pose().scale(0.65f, 0.65f);
        String glyph = look.glyph();
        g.text(UiKit.font(), glyph, -UiKit.font().width(glyph) / 2, 0, tc, false);
        g.pose().popMatrix();
        if (badge) g.fill(cx + 3, cy - 5, cx + 5, cy - 3, 0xFF30D158);
    }

    /** Zoomed out: a small square dot (two fills, cheap even with hundreds on screen). */
    private static void dot(GuiGraphicsExtractor g, String type, int cx, int cy, boolean confirmed) {
        var look = nl.smartphonemod.worldmap.StructureTypes.look(nl.smartphonemod.worldmap.StructureTypes.family(type));
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xE0101014);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, confirmed ? look.color() : (look.color() & 0x00FFFFFF) | 0xC0000000);
    }

    private void drawStructures(GuiGraphicsExtractor g, String dim, double left, double top, int mouseX, int mouseY) {
        icons.clear();
        int x = getX(), y = getY();
        for (S2C.StructureEntry e : WorldStructures.all(dim)) {
            String fam = nl.smartphonemod.worldmap.StructureTypes.family(e.type());
            if (WorldStructures.hidden(fam)) continue;
            int sx = (int) Math.round(x + (e.x() - left) / scale), sz = (int) Math.round(y + (e.z() - top) / scale);
            if (sx < x - 8 || sz < y - 8 || sx > x + width + 8 || sz > y + height + 8) continue;
            boolean sel = selected != null && selected.x() == e.x() && selected.z() == e.z() && selected.type().equals(e.type());
            boolean hover = Math.abs(mouseX - sx) <= 5 && Math.abs(mouseY - sz) <= 5;
            if (scale > 12 && !sel && !hover) dot(g, e.type(), sx, sz, e.status() == 1); // zoomed out: small dots
            else icon(g, e.type(), sx, sz, e.status() == 1, sel || hover);
            icons.add(new Object[]{sx, sz, e});
        }
    }

    /** The card for a tapped structure: name, where, how far, status, navigate and save as waypoint. */
    private void drawCard(GuiGraphicsExtractor g, Minecraft mc, int mouseX, int mouseY) {
        for (S2C.StructureEntry now : WorldStructures.all(dimension())) // newest status (after "Check" or a chunk load)
            if (now.x() == selected.x() && now.z() == selected.z() && now.type().equals(selected.type())) { selected = now; break; }
        S2C.StructureEntry e = selected;
        boolean admin = WorldTiles.info != null && WorldTiles.info.admin();
        int cw = Math.min(width - 12, 230), ch = admin ? 60 : 44, cx = getX() + (width - cw) / 2, cy = getY() + height - ch - 16;
        cardBox = new int[]{cx, cy, cw, ch};
        UiKit.roundRect(g, cx, cy, cw, ch, 8, 0xF21C1C1E);
        icon(g, e.type(), cx + 11, cy + 11, e.status() == 1, false);
        int dist = viewingHere() ? (int) Math.hypot(e.x() - mc.player.getX(), e.z() - mc.player.getZ()) : -1;
        String status = Component.translatable(e.status() == 1 ? "smartphone.worldmap.confirmed" : "smartphone.worldmap.possible").getString();
        int sw = (int) (UiKit.font().width(status) * 0.75f) + 8;
        g.text(UiKit.font(), UiKit.ellipsize(WorldStructures.variantName(e.type()), cw - 30 - sw), cx + 22, cy + 5, 0xFFFFFFFF, false);
        UiKit.roundRect(g, cx + cw - 5 - sw, cy + 5, sw, 9, 4, e.status() == 1 ? 0xFF1E5E33 : 0xFF3A3A3C);
        g.pose().pushMatrix();
        g.pose().translate(cx + cw - 1 - sw, cy + 7);
        g.pose().scale(0.75f, 0.75f);
        g.text(UiKit.font(), status, 0, 0, e.status() == 1 ? 0xFF30D158 : 0xFFD1D1D6, false);
        g.pose().popMatrix();
        g.pose().pushMatrix();
        g.pose().translate(cx + 22, cy + 16);
        g.pose().scale(0.8f, 0.8f);
        g.text(UiKit.font(), "X " + e.x() + "  Z " + e.z() + (dist >= 0 ? "  ·  " + dist + " m" : ""), 0, 0, 0xFFAEAEB2, false);
        g.pose().popMatrix();
        int bw = (cw - 15) / 2, by = cy + (admin ? 27 : ch - 17);
        navBtn = new int[]{cx + 5, by, bw, 13};
        wpBtn = new int[]{cx + 10 + bw, by, bw, 13};
        boolean nav = ClientPhoneState.navigationTarget == -1 && ClientPhoneState.adhocTarget != null
                && ClientPhoneState.adhocTarget.x() == e.x() && ClientPhoneState.adhocTarget.z() == e.z();
        UiKit.roundRect(g, navBtn[0], navBtn[1], navBtn[2], navBtn[3], 6, inside(navBtn, mouseX, mouseY) ? 0xFF3395FF : 0xFF0A84FF);
        UiKit.textCentered(g, Component.translatable(nav ? "smartphone.map.stop_nav" : "smartphone.map.navigate"), navBtn[0] + bw / 2, by + 3, 0xFFFFFFFF);
        UiKit.roundRect(g, wpBtn[0], wpBtn[1], wpBtn[2], wpBtn[3], 6, inside(wpBtn, mouseX, mouseY) ? 0xFF48484A : 0xFF3A3A3C);
        UiKit.textCentered(g, Component.translatable("smartphone.worldmap.save_waypoint"), wpBtn[0] + bw / 2, by + 3, 0xFFFFFFFF);
        checkBtn = tpBtn = null;
        if (admin) {
            int by2 = by + 16;
            checkBtn = new int[]{cx + 5, by2, bw, 13};
            tpBtn = new int[]{cx + 10 + bw, by2, bw, 13};
            UiKit.roundRect(g, checkBtn[0], by2, bw, 13, 6, inside(checkBtn, mouseX, mouseY) ? 0xFF48484A : 0xFF3A3A3C);
            UiKit.textCentered(g, Component.translatable("smartphone.worldmap.check"), checkBtn[0] + bw / 2, by2 + 3, e.status() == 1 ? 0xFF8E8E93 : 0xFFFFFFFF);
            UiKit.roundRect(g, tpBtn[0], by2, bw, 13, 6, inside(tpBtn, mouseX, mouseY) ? 0xFF48484A : 0xFF3A3A3C);
            UiKit.textCentered(g, Component.translatable("smartphone.worldmap.teleport"), tpBtn[0] + bw / 2, by2 + 3, 0xFFFFD60A);
        }
    }

    /** The filter list: every structure family with a tick, its icon, its name and how many are on screen. */
    private void drawPanel(GuiGraphicsExtractor g, String dim, double left, double top, int mouseX, int mouseY) {
        var all = WorldStructures.all(dim);
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (String f : nl.smartphonemod.worldmap.StructureTypes.knownFamilies()) counts.put(f, 0);
        double right = left + width * scale, bottom = top + height * scale;
        for (S2C.StructureEntry e : all) {
            String f = nl.smartphonemod.worldmap.StructureTypes.family(e.type());
            counts.putIfAbsent(f, 0);
            if (e.x() >= left && e.x() <= right && e.z() >= top && e.z() <= bottom) counts.merge(f, 1, Integer::sum);
        }
        S2C.WorldMapInfo info = WorldTiles.info;
        boolean admin = info != null && info.admin();
        int pw = Math.min(width - 8, 150), px = getX() + 4, py = getY() + 22, ph = height - 26 - (cardBox != null ? cardBox[3] + 6 : 0);
        panelBox = new int[]{px, py, pw, ph};
        UiKit.roundRect(g, px, py, pw, ph, 8, 0xF21C1C1E);
        // header: all / none
        int hx = px + 6, hy = py + 4;
        g.text(UiKit.font(), Component.translatable("smartphone.worldmap.filter"), hx, hy + 1, 0xFFFFFFFF, false);
        String allTxt = Component.translatable("smartphone.worldmap.all").getString(), noneTxt = Component.translatable("smartphone.worldmap.none").getString();
        int nw = UiKit.font().width(noneTxt), aw = UiKit.font().width(allTxt);
        g.text(UiKit.font(), noneTxt, px + pw - 6 - nw, hy + 1, 0xFF0A84FF, false);
        g.text(UiKit.font(), allTxt, px + pw - 12 - nw - aw, hy + 1, 0xFF0A84FF, false);
        panelRows = new ArrayList<>();
        panelRows.add(new Object[]{"*all", px + pw - 12 - nw - aw, hy, aw, 10});
        panelRows.add(new Object[]{"*none", px + pw - 6 - nw, hy, nw, 10});
        int rowH = 13, listTop = py + 17, visibleRows = Math.max(1, (ph - 19) / rowH);
        List<String> fams = new ArrayList<>(counts.keySet());
        panelScroll = Math.clamp(panelScroll, 0, Math.max(0, fams.size() - visibleRows));
        g.enableScissor(px, listTop, px + pw, py + ph - 2);
        for (int i = panelScroll; i < fams.size() && i < panelScroll + visibleRows + 1; i++) {
            String f = fams.get(i);
            int ry = listTop + (i - panelScroll) * rowH;
            boolean shown = !WorldStructures.hidden(f);
            boolean over = mouseX >= px && mouseX < px + pw && mouseY >= ry && mouseY < ry + rowH;
            if (over) g.fill(px + 2, ry, px + pw - 2, ry + rowH, 0x22FFFFFF);
            g.fill(px + 6, ry + 3, px + 13, ry + 10, 0xFF8E8E93);
            g.fill(px + 7, ry + 4, px + 12, ry + 9, shown ? 0xFF0A84FF : 0xFF1C1C1E);
            icon(g, f, px + 21, ry + 6, true, false, false);
            int countW = 22 + (admin ? 16 : 0);
            g.text(UiKit.font(), UiKit.ellipsize(WorldStructures.name(f), pw - 30 - countW), px + 30, ry + 2, shown ? 0xFFFFFFFF : 0xFF8E8E93, false);
            String c = String.valueOf(counts.get(f));
            g.text(UiKit.font(), c, px + pw - 6 - (admin ? 16 : 0) - UiKit.font().width(c), ry + 2, 0xFF8E8E93, false);
            panelRows.add(new Object[]{f, px, ry, pw - (admin ? 16 : 0), rowH});
            if (admin) { // "players see this" switch
                boolean forPlayers = info.playerStructures().contains("*") || info.playerStructures().contains(f);
                int sx = px + pw - 15;
                UiKit.roundRect(g, sx, ry + 3, 11, 7, 3, forPlayers ? 0xFF30D158 : 0xFF48484A);
                UiKit.circle(g, forPlayers ? sx + 8 : sx + 3, ry + 6, 2, 0xFFFFFFFF);
                panelRows.add(new Object[]{"*players:" + f, sx - 2, ry, 15, rowH});
            }
        }
        g.disableScissor();
    }

    private static void blitTile(GuiGraphicsExtractor g, WorldTiles.Entry e, double sx, double sz, double size) {
        int ix = (int) Math.floor(sx), iz = (int) Math.floor(sz), is = (int) Math.ceil(sx + size) - ix;
        g.blit(GuiPipeline.TEXTURED, e.texture, ix, iz, 0, 0, is, is, Tile.SIZE, Tile.SIZE, Tile.SIZE, Tile.SIZE);
    }

    private static void blitTex(GuiGraphicsExtractor g, net.minecraft.resources.Identifier tex, double sx, double sz, double size) {
        int ix = (int) Math.floor(sx), iz = (int) Math.floor(sz), is = (int) Math.ceil(sx + size) - ix;
        g.blit(GuiPipeline.TEXTURED, tex, ix, iz, 0, 0, is, is, Tile.SIZE, Tile.SIZE, Tile.SIZE, Tile.SIZE);
    }

    /** Lines every 16 .. 16384 blocks (whatever gives ~50 px), brighter on X = 0 and Z = 0, with labels when big. */
    private void drawGrid(GuiGraphicsExtractor g, double left, double top) {
        int x = getX(), y = getY();
        int step = 16;
        while (step / scale < 50 && step < 16384) step *= 2;
        long i0 = (long) Math.floor(left / step), i1 = (long) Math.floor((left + width * scale) / step);
        for (long i = i0; i <= i1; i++) {
            int sx = (int) Math.round(x + (i * step - left) / scale);
            g.fill(sx, y, sx + 1, y + height, i == 0 ? 0x70FFFFFF : 0x2CFFFFFF);
            if (big && i != i0) label(g, String.valueOf(i * step), sx + 2, y + 22);
        }
        long j0 = (long) Math.floor(top / step), j1 = (long) Math.floor((top + height * scale) / step);
        for (long j = j0; j <= j1; j++) {
            int sz = (int) Math.round(y + (j * step - top) / scale);
            g.fill(x, sz, x + width, sz + 1, j == 0 ? 0x70FFFFFF : 0x2CFFFFFF);
            if (big && j != j0) label(g, String.valueOf(j * step), x + 3, sz + 2);
        }
    }

    private static void label(GuiGraphicsExtractor g, String s, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.7f, 0.7f);
        g.text(UiKit.font(), s, 0, 0, 0xB0FFFFFF, true);
        g.pose().popMatrix();
    }

    /** Dark diagonal hatching: what you can't see (or what hasn't loaded). */
    private static void hatch(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF1A1C22);
        // diagonal lines: one rotated fill per line instead of one fill per pixel
        int len = (int) Math.ceil(Math.hypot(w, h)) + 2;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) (Math.PI / 4));
        for (float off = -len; off < len; off += 4.24f) {
            g.pose().pushMatrix();
            g.pose().translate(0, off);
            g.fill(0, 0, len, 1, 0xFF23262E);
            g.pose().popMatrix();
        }
        g.pose().popMatrix();
    }

    /** The biome at a screen spot, or null. */
    public String biomeAtScreen(double mx, double my) {
        double left = centerX - width / 2.0 * scale, top = centerZ - height / 2.0 * scale;
        return biomeAt(dimension(), level(), left + (mx - getX()) * scale, top + (my - getY()) * scale);
    }

    private static String biomeAt(String dim, int lvl, double bx, double bz) {
        int span = Tile.span(lvl), bpp = Tile.blocksPerPixel(lvl);
        int tx = Math.floorDiv((int) Math.floor(bx), span), tz = Math.floorDiv((int) Math.floor(bz), span);
        WorldTiles.Entry e = WorldTiles.get(dim, lvl, tx, tz);
        if (e == null) return null;
        int px = Math.floorMod((int) Math.floor(bx), span) / bpp, pz = Math.floorMod((int) Math.floor(bz), span) / bpp;
        return e.biome(Math.clamp(px, 0, Tile.SIZE - 1), Math.clamp(pz, 0, Tile.SIZE - 1));
    }

    public static String biomeName(String id) {
        int c = id.indexOf(':');
        String key = "biome." + (c < 0 ? "minecraft." + id : id.substring(0, c) + "." + id.substring(c + 1));
        return Component.translatableWithFallback(key, id.substring(c + 1).replace('_', ' ')).getString();
    }

    private void overlays(GuiGraphicsExtractor g, Minecraft mc, String dim, double left, double top, boolean here) {
        int x = getX(), y = getY();
        for (S2C.WaypointEntry wp : ClientPhoneState.waypoints) {
            if (!wp.dimension().equals(dim)) continue;
            int px = (int) Math.round(x + (wp.x() + 0.5 - left) / scale), pz = (int) Math.round(y + (wp.z() + 0.5 - top) / scale);
            boolean nav = wp.id() == ClientPhoneState.navigationTarget;
            diamond(g, px, pz, 4, 0xFF000000);
            diamond(g, px, pz, 3, nav ? 0xFFFF9F0A : 0xFF0A84FF);
            g.text(UiKit.font(), wp.name(), px + 5, pz - 4, 0xFFFFFFFF, true);
        }
        if (!here) return; // positions and yourself only in your own dimension
        var self = mc.player.getUUID();
        for (S2C.PlayerPos pos : ClientPhoneState.positions) {
            if (pos.uuid().equals(self)) continue;
            int px = (int) Math.round(x + (pos.x() - left) / scale), pz = (int) Math.round(y + (pos.z() - top) / scale);
            g.fill(px - 3, pz - 3, px + 3, pz + 3, 0xFF000000);
            g.fill(px - 2, pz - 2, px + 2, pz + 2, pos.friend() ? 0xFF30D158 : 0xFFFFD60A);
            g.text(UiKit.font(), (pos.friend() ? "★ " : "") + pos.name(), px + 4, pz - 4, 0xFFFFFFFF, true);
        }
        int cx = (int) Math.round(x + (mc.player.getX() - left) / scale), cz = (int) Math.round(y + (mc.player.getZ() - top) / scale);
        float yaw = (float) Math.toRadians(mc.player.getYRot());
        for (int i = 2; i <= 7; i++) {
            int hx = cx + Math.round(-Mth.sin(yaw) * i), hz = cz + Math.round(Mth.cos(yaw) * i);
            g.fill(hx, hz, hx + 1, hz + 1, 0xFFFFFFFF);
        }
        UiKit.circle(g, cx, cz, 4, 0xFF000000);
        UiKit.circle(g, cx, cz, 3, 0xFFFFFFFF);
        UiKit.circle(g, cx, cz, 2, 0xFF0A84FF);
    }

    private static void diamond(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
        for (int i = -r; i <= r; i++) {
            int wd = r - Math.abs(i);
            g.fill(cx - wd, cy + i, cx + wd + 1, cy + i + 1, color);
        }
    }

    private static void scaleBar(GuiGraphicsExtractor g, int x, int y) {
        int[] nice = {10, 25, 50, 100, 250, 500, 1000, 2500, 5000, 10000};
        int blocks = nice[nice.length - 1];
        for (int n : nice) if (n / scale >= 28) { blocks = n; break; }
        int len = (int) Math.round(blocks / scale);
        g.fill(x, y + 4, x + len, y + 6, 0xFFFFFFFF);
        g.fill(x, y + 1, x + 1, y + 6, 0xFFFFFFFF);
        g.fill(x + len - 1, y + 1, x + len, y + 6, 0xFFFFFFFF);
        String label = blocks >= 1000 ? (blocks / 1000.0 + "").replace(".0", "") + " km" : blocks + " m";
        g.text(UiKit.font(), label, x + len + 4, y - 1, 0xFFFFFFFF, true);
    }

    private boolean dragging;
    /** The map being panned with the middle button: screens only pass left-button drags on by themselves. */
    private static WorldMapWidget middleDrag;

    /** Called by the screens: a middle-button drag goes to the map it started on. */
    public static boolean routeDrag(MouseButtonEvent event, double dx, double dy) {
        if (middleDrag == null || event.button() != InputConstants.MOUSE_BUTTON_MIDDLE) return false;
        middleDrag.onDrag(event, dx, dy);
        return true;
    }

    public static void endDrag() {
        middleDrag = null;
    }

    @Override
    protected boolean isValidClickButton(net.minecraft.client.input.MouseButtonInfo info) {
        int b = info.button();
        return b == InputConstants.MOUSE_BUTTON_LEFT || b == InputConstants.MOUSE_BUTTON_MIDDLE || b == InputConstants.MOUSE_BUTTON_RIGHT;
    }

    private static boolean isLeft(MouseButtonEvent e) {
        return e.button() == InputConstants.MOUSE_BUTTON_LEFT;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        dragging = false;
        if (event.button() == InputConstants.MOUSE_BUTTON_MIDDLE) { // middle button: always pan
            selected = null;
            dragging = true;
            middleDrag = this;
            return;
        }
        if (!isLeft(event)) { // right click: highlight this biome (again: off)
            String b = biomeAtScreen(mx, my);
            highlight = b == null || b.equals(highlight) ? null : b;
            UiKit.click();
            return;
        }
        int ex = getX() + width - 36, ey = getY() + 4;
        if (onExpand != null && mx >= ex && mx < ex + 14 && my >= ey && my < ey + 14) {
            UiKit.click();
            onExpand.run();
            return;
        }
        int bx = getX() + width - 18, by = getY() + 4;
        if (mx >= bx && mx < bx + 14 && my >= by && my < by + 14) {
            if (!viewingHere()) setDimension(Minecraft.getInstance().level.dimension().identifier().toString());
            viewDim = null;
            follow = true;
            UiKit.click();
            return;
        }
        int fx = getX() + 4, fy = getY() + 4;
        if (mx >= fx && mx < fx + 14 && my >= fy && my < fy + 14) {
            panelOpen = !panelOpen;
            UiKit.click();
            return;
        }
        if (panelOpen && inside(panelBox, mx, my)) {
            for (Object[] r : panelRows) {
                if (mx >= (int) r[1] && mx < (int) r[1] + (int) r[3] && my >= (int) r[2] && my < (int) r[2] + (int) r[4]) {
                    String what = (String) r[0];
                    UiKit.click();
                    if (what.equals("*all") || what.equals("*none")) {
                        for (String f : nl.smartphonemod.worldmap.StructureTypes.knownFamilies()) WorldStructures.setHidden(f, what.equals("*none"));
                    } else if (what.startsWith("*players:")) {
                        String f = what.substring(9);
                        var info = WorldTiles.info;
                        boolean now = info.playerStructures().contains("*") || info.playerStructures().contains(f);
                        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new nl.smartphonemod.network.C2S.WorldMapTypeToggle(f, !now));
                    } else {
                        WorldStructures.setHidden(what, !WorldStructures.hidden(what));
                    }
                    return;
                }
            }
            return;
        }
        if (selected != null && inside(cardBox, mx, my)) {
            S2C.StructureEntry e = selected;
            if (inside(navBtn, mx, my)) {
                boolean nav = ClientPhoneState.navigationTarget == -1 && ClientPhoneState.adhocTarget != null
                        && ClientPhoneState.adhocTarget.x() == e.x() && ClientPhoneState.adhocTarget.z() == e.z();
                if (nav) ClientPhoneState.navigationTarget = 0;
                else {
                    ClientPhoneState.adhocTarget = new S2C.WaypointEntry(-1, WorldStructures.variantName(e.type()), dimension(), e.x(), 64, e.z());
                    ClientPhoneState.navigationTarget = -1;
                }
                UiKit.click();
            } else if (inside(wpBtn, mx, my)) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new nl.smartphonemod.network.C2S.WorldMapWaypoint(
                        WorldStructures.name(e.type()), dimension(), e.x(), e.z()));
                UiKit.click();
                selected = null;
            } else if (inside(checkBtn, mx, my) && e.status() != 1) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new nl.smartphonemod.network.C2S.WorldMapCheck(dimension(), e.x(), e.z()));
                UiKit.click();
            } else if (inside(tpBtn, mx, my)) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new nl.smartphonemod.network.C2S.WorldMapTeleport(dimension(), e.x(), e.z()));
                UiKit.click();
            }
            return;
        }
        // a structure icon?
        Object[] best = null;
        double bestD = 49;
        for (Object[] ic : icons) {
            double d = Math.pow((int) ic[0] - mx, 2) + Math.pow((int) ic[1] - my, 2);
            if (d < bestD) {
                bestD = d;
                best = ic;
            }
        }
        if (best != null) {
            selected = (S2C.StructureEntry) best[2];
            UiKit.click();
            return;
        }
        selected = null;
        // admins: shift-click teleports there
        if (event.hasShiftDown() && WorldTiles.info != null && WorldTiles.info.admin()) {
            double left = centerX - width / 2.0 * scale, top = centerZ - height / 2.0 * scale;
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new nl.smartphonemod.network.C2S.WorldMapTeleport(dimension(),
                    (int) Math.floor(left + (mx - getX()) * scale), (int) Math.floor(top + (my - getY()) * scale)));
            UiKit.click();
            follow = true;
            return;
        }
        dragging = true;
        dragX = centerX;
        dragZ = centerZ;
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) return;
        follow = false;
        centerX -= dx * scale;
        centerZ -= dy * scale;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (sy == 0) return false;
        if (panelOpen && inside(panelBox, mx, my)) {
            panelScroll += sy > 0 ? -1 : 1;
            return true;
        }
        // zoom around the mouse
        double bx = centerX + (mx - getX() - width / 2.0) * scale, bz = centerZ + (my - getY() - height / 2.0) * scale;
        double old = scale;
        scale = Math.clamp(scale * (sy > 0 ? 0.8 : 1.25), 1, MAX_SCALE);
        if (!follow) {
            centerX = bx - (bx - centerX) * scale / old;
            centerZ = bz - (bz - centerZ) * scale / old;
        }
        return true;
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
