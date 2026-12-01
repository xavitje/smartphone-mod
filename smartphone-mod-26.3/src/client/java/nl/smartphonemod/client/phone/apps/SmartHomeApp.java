package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Home: your smart switches by room, each with a switch you can flip from anywhere, a whole room at once, and the
 * switches of friends who share theirs with you. Tap a switch (your own) to rename it, put it in a room or share it.
 */
public class SmartHomeApp extends PhoneApp {
    private boolean requested;
    private S2C.SmartEntry editing;
    private boolean editShared;

    @Override
    public String id() {
        return "smarthome";
    }

    @Override
    protected void build(LinearLayout col) {
        if (editing != null) {
            buildEdit(col);
            return;
        }
        header(col, Component.translatable("smartphone.app.smarthome"), null);
        if (!requested) {
            requested = true;
            ClientPlayNetworking.send(C2S.SmartList.INSTANCE);
        }
        List<S2C.SmartEntry> all = ClientPhoneState.smartSwitches;
        if (all == null) {
            col.addChild(new UiKit.Label(Component.translatable("smartphone.loading"), UiKit.TEXT_3, w));
            return;
        }
        long on = all.stream().filter(S2C.SmartEntry::on).count();
        col.addChild(new UiKit.Label(all.isEmpty() ? Component.translatable("smartphone.smart.empty_sub")
                : Component.translatable("smartphone.smart.summary", on, all.size()), UiKit.TEXT_2, w).scale(0.85f), s -> s.paddingBottom(2));
        UiKit.ScrollList list = list("switches", 3, true);
        col.addChild(list);
        List<UiKit.Row> rows = new ArrayList<>();
        if (all.isEmpty()) {
            rows.add(UiKit.textRow(Component.translatable("smartphone.smart.empty"), UiKit.TEXT_2));
            rows.add(UiKit.textRow(Component.translatable("smartphone.smart.empty_hint"), UiKit.TEXT_3));
        }
        // your own, by room (rooms in the order they come, "no room" last); then friends' switches
        Map<String, List<S2C.SmartEntry>> rooms = new LinkedHashMap<>();
        List<S2C.SmartEntry> noRoom = new ArrayList<>(), shared = new ArrayList<>();
        for (S2C.SmartEntry e : all) {
            if (!e.mine()) shared.add(e);
            else if (e.room().isBlank()) noRoom.add(e);
            else rooms.computeIfAbsent(e.room(), k -> new ArrayList<>()).add(e);
        }
        if (!noRoom.isEmpty() && !rooms.isEmpty()) rooms.put("", noRoom);
        else if (!noRoom.isEmpty()) rooms.put("", noRoom);
        for (var room : rooms.entrySet()) {
            String name = room.getKey().isBlank() ? (rooms.size() == 1 ? Component.translatable("smartphone.smart.my_switches").getString()
                    : Component.translatable("smartphone.smart.no_room").getString()) : room.getKey();
            rows.add(new RoomRow(name, room.getKey(), room.getValue()));
            for (S2C.SmartEntry e : room.getValue()) rows.add(new SwitchRow(e));
        }
        if (!shared.isEmpty()) {
            rows.add(new RoomRow(Component.translatable("smartphone.smart.shared").getString(), null, shared));
            for (S2C.SmartEntry e : shared) rows.add(new SwitchRow(e));
        }
        list.rows(rows);
    }

    /** Flips one switch right away on screen; the server confirms with a new list. */
    private void flip(S2C.SmartEntry e, boolean on) {
        replace(e, on);
        UiKit.click();
        ClientPlayNetworking.send(new C2S.SmartSet(e.dimension(), e.pos(), on));
        phone.refresh();
    }

    private void replace(S2C.SmartEntry e, boolean on) {
        List<S2C.SmartEntry> list = new ArrayList<>(ClientPhoneState.smartSwitches);
        for (int i = 0; i < list.size(); i++) {
            S2C.SmartEntry x = list.get(i);
            if (x.dimension().equals(e.dimension()) && x.pos().equals(e.pos()))
                list.set(i, new S2C.SmartEntry(x.dimension(), x.pos(), x.name(), x.room(), on, x.owner(), x.mine(), x.shared()));
        }
        ClientPhoneState.smartSwitches = list;
    }

    private static void drawSwitch(GuiGraphicsExtractor g, int sx, int sy, boolean on) {
        int sw = 24, sh = 14;
        UiKit.roundRect(g, sx, sy, sw, sh, sh / 2, on ? UiKit.ORANGE : UiKit.SURFACE_3);
        int knob = on ? sx + sw - sh + 1 : sx + 1;
        UiKit.circle(g, knob + (sh - 2) / 2, sy + sh / 2, (sh - 2) / 2, 0xFFFFFFFF);
    }

    /** A room title with "all on" / "all off" (only for your own rooms). */
    private class RoomRow implements UiKit.Row {
        private final String title;
        private final String room; // null = friends' switches (no room buttons)
        private final List<S2C.SmartEntry> entries;

        RoomRow(String title, String room, List<S2C.SmartEntry> entries) {
            this.title = title;
            this.room = room;
            this.entries = entries;
        }

        @Override
        public int height(int width) {
            return 16;
        }

        private int[] pills(int width) {
            int pw = 34;
            return new int[]{width - 2 * pw - 4, width - pw, pw};
        }

        @Override
        public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
            g.text(font, PhoneFont.bold(Component.literal(UiKit.ellipsize(title, width - (room != null ? 80 : 4)))), x + 2, y + 5, UiKit.TEXT, false);
            if (room == null) return;
            int[] p = pills(width);
            boolean anyOff = entries.stream().anyMatch(e -> !e.on()), anyOn = entries.stream().anyMatch(S2C.SmartEntry::on);
            pill(g, x + p[0], y + 2, p[2], Component.translatable("smartphone.smart.all_on"), anyOff, my >= 0 && mx >= p[0] && mx < p[0] + p[2]);
            pill(g, x + p[1], y + 2, p[2], Component.translatable("smartphone.smart.all_off"), anyOn, my >= 0 && mx >= p[1] && mx < p[1] + p[2]);
        }

        private void pill(GuiGraphicsExtractor g, int x, int y, int w, Component label, boolean useful, boolean over) {
            UiKit.roundRect(g, x, y, w, 12, 6, over ? UiKit.SURFACE_3 : UiKit.SURFACE_2);
            g.pose().pushMatrix();
            g.pose().translate(x + (w - font.width(label) * 0.8f) / 2f, y + 3);
            g.pose().scale(0.8f, 0.8f);
            g.text(font, label, 0, 0, useful ? UiKit.ORANGE : UiKit.TEXT_3, false);
            g.pose().popMatrix();
        }

        @Override
        public boolean clickable() {
            return room != null;
        }

        @Override
        public void click(int mx, int my, int width) {
            if (room == null) return;
            int[] p = pills(width);
            Boolean on = mx >= p[0] && mx < p[0] + p[2] ? Boolean.TRUE : mx >= p[1] && mx < p[1] + p[2] ? Boolean.FALSE : null;
            if (on == null) return;
            UiKit.click();
            for (S2C.SmartEntry e : entries) replace(e, on);
            ClientPlayNetworking.send(new C2S.SmartRoom(room, on));
            phone.refresh();
        }
    }

    /** One switch: icon, name, where it is (or whose it is), and the switch on the right. */
    private class SwitchRow implements UiKit.Row {
        private final S2C.SmartEntry e;

        SwitchRow(S2C.SmartEntry e) {
            this.e = e;
        }

        @Override
        public int height(int width) {
            return 28;
        }

        @Override
        public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
            UiKit.roundRect(g, x, y, width, 28, 8, hovered ? UiKit.SURFACE_2 : UiKit.SURFACE);
            // icon: a lamp that lights up
            int ix = x + 5, iy = y + 5;
            UiKit.roundRect(g, ix, iy, 18, 18, 6, e.on() ? UiKit.ORANGE : UiKit.SURFACE_3);
            int c = e.on() ? 0xFFFFFFFF : UiKit.TEXT_2;
            UiKit.circle(g, ix + 9, iy + 7, 4, c);
            g.fill(ix + 7, iy + 11, ix + 11, iy + 14, c);
            g.fill(ix + 8, iy + 14, ix + 10, iy + 15, c);
            int tx = x + 28, maxW = width - 28 - 34;
            g.text(font, PhoneFont.bold(Component.literal(UiKit.ellipsize(e.name(), maxW))), tx, y + 5, UiKit.TEXT, false);
            String sub = e.mine()
                    ? Component.translatable(e.on() ? "smartphone.smart.on" : "smartphone.smart.off").getString() + " · " + e.pos().getX() + ", " + e.pos().getY() + ", " + e.pos().getZ()
                    : Component.translatable("smartphone.smart.of", e.owner()).getString() + (e.room().isBlank() ? "" : " · " + e.room());
            g.pose().pushMatrix();
            g.pose().translate(tx, y + 16);
            g.pose().scale(0.8f, 0.8f);
            g.text(font, UiKit.ellipsize(sub, (int) (maxW / 0.8f)), 0, 0, e.on() ? UiKit.ORANGE : UiKit.TEXT_2, false);
            g.pose().popMatrix();
            drawSwitch(g, x + width - 30, y + 7, e.on());
        }

        @Override
        public boolean clickable() {
            return true;
        }

        @Override
        public void click(int mx, int my, int width) {
            if (mx >= width - 34 || !e.mine()) {
                flip(e, !e.on());
                return;
            }
            editing = e; // your own: settings
            editShared = e.shared();
            fields.put("sw_name", e.name());
            fields.put("sw_room", e.room());
            phone.refresh();
        }
    }

    // ------------------------------------------------------------------ settings of one switch

    private void buildEdit(LinearLayout col) {
        header(col, Component.translatable("smartphone.smart.settings"), null);
        col.addChild(new UiKit.Label(Component.literal(editing.pos().getX() + ", " + editing.pos().getY() + ", " + editing.pos().getZ()
                + " · " + editing.dimension().replace("minecraft:", "")), UiKit.TEXT_3, w).scale(0.8f));
        col.addChild(new UiKit.Label(Component.translatable("smartphone.smart.name"), UiKit.TEXT_2, w).scale(0.85f));
        col.addChild(field("sw_name", w, Component.translatable("smartphone.smart.name_hint"), 20, this::save));
        col.addChild(new UiKit.Label(Component.translatable("smartphone.smart.room"), UiKit.TEXT_2, w).scale(0.85f));
        col.addChild(field("sw_room", w, Component.translatable("smartphone.smart.room_hint"), 20, this::save));
        // rooms you already have, to pick with one tap
        List<String> existing = new ArrayList<>();
        for (S2C.SmartEntry e : ClientPhoneState.smartSwitches) if (e.mine() && !e.room().isBlank() && !existing.contains(e.room())) existing.add(e.room());
        if (!existing.isEmpty()) {
            LinearLayout chips = LinearLayout.horizontal().spacing(3);
            int used = 0;
            for (String r : existing) {
                int cw = Math.min(w, font.width(r) + 12);
                if (used + cw > w) break;
                used += cw + 3;
                chips.addChild(new UiKit.Button(cw, 13, Component.literal(r), UiKit.Style.GREY, UiKit.TEXT_2, () -> {
                    fields.put("sw_room", r);
                    phone.refresh();
                }));
            }
            col.addChild(chips);
        }
        col.addChild(new UiKit.ToggleRow(w, Component.translatable("smartphone.smart.share"), editShared, () -> {
            editShared = !editShared;
            phone.refresh();
        }), s -> s.paddingTop(3));
        col.addChild(new UiKit.Label(Component.translatable("smartphone.smart.share_hint"), UiKit.TEXT_3, w).scale(0.8f));
        LinearLayout row = LinearLayout.horizontal().spacing(4);
        int bw = (w - 4) / 2;
        row.addChild(new UiKit.Button(bw, 18, Component.translatable("smartphone.smart.save"), UiKit.Style.FILLED, UiKit.ORANGE, this::save));
        row.addChild(new UiKit.Button(bw, 18, Component.translatable("smartphone.smart.cancel"), UiKit.Style.GREY, UiKit.TEXT_2, () -> {
            editing = null;
            phone.refresh();
        }));
        col.addChild(row, s -> s.paddingTop(3));
    }

    private void save() {
        if (editing == null) return;
        ClientPlayNetworking.send(new C2S.SmartEdit(editing.dimension(), editing.pos(), text("sw_name"), text("sw_room"), editShared));
        editing = null;
        phone.refresh();
    }

    @Override
    public boolean handleBack() {
        if (editing == null) return false;
        editing = null;
        phone.refresh();
        return true;
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update == PhoneScreen.Update.SMART && editing == null) phone.refresh();
    }
}
