package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.PlayerNames;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.Conv;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Search everything from the home screen: apps, players, waypoints and parkour courses. */
public class SearchApp extends PhoneApp {
    private boolean requested;
    private String shownQuery = "";

    public SearchApp() {}

    public SearchApp(String initial) {
        fields.put("q", initial);
    }

    @Override
    public String id() {
        return "search";
    }

    @Override
    protected boolean wallpaper() {
        return true;
    }

    private static boolean matches(String text, String q) {
        return text.toLowerCase(Locale.ROOT).contains(q);
    }

    @Override
    protected void build(LinearLayout col) {
        if (!requested) {
            requested = true;
            ClientPlayNetworking.send(C2S.MapRequest.INSTANCE);
            ClientPlayNetworking.send(C2S.ParkourRequest.INSTANCE);
            ClientPlayNetworking.send(C2S.ContactsRequest.INSTANCE);
            // structures around you, so "village" or "stronghold" finds the nearest one
            if (mc.player != null && ClientPlayNetworking.canSend(C2S.WorldMapStructures.ID)) {
                int r = nl.smartphonemod.client.worldmap.WorldTiles.info != null ? nl.smartphonemod.client.worldmap.WorldTiles.info.structureRadius() : 768;
                int px = mc.player.getBlockX(), pz = mc.player.getBlockZ();
                nl.smartphonemod.client.worldmap.WorldStructures.ask(mc.level.dimension().identifier().toString(), px - r, pz - r, px + r, pz + r,
                        mc.player.getX(), mc.player.getZ());
            }
        }
        header(col, Component.translatable("smartphone.search.title"), null);
        col.addChild(field("q", w, Component.translatable("smartphone.search.hint"), 32, this::openFirst));
        focusKey = "q";
        String q = text("q").toLowerCase(Locale.ROOT);
        shownQuery = q;
        UiKit.ScrollList list = list("results", 3, true);
        col.addChild(list);
        List<UiKit.Row> rows = new ArrayList<>();
        results.clear();
        if (!q.isEmpty()) {
            // Apps
            List<UiKit.Row> apps = new ArrayList<>();
            for (String id : HomeApp.appIds()) {
                if ("cctv".equals(id) && !ClientPhoneState.cctvView) continue;
                String name = Component.translatable("smartphone.app." + id).getString();
                if (!matches(name, q) && !matches(id, q)) continue;
                Runnable open = () -> phone.replace(HomeApp.create(id));
                results.add(open);
                apps.add(new UiKit.ListRow((g, x, y, size) -> g.blit(RenderPipelines.GUI_TEXTURED,
                        SmartphoneMod.id("textures/gui/app/" + id + ".png"), x, y, 0, 0, size, size, 64, 64, 64, 64),
                        Component.literal(name), Component.translatable("smartphone.search.app"), Component.literal("›"), UiKit.TEXT_3, open));
            }
            section(rows, "smartphone.search.apps", apps);
            // Players
            List<UiKit.Row> players = new ArrayList<>();
            for (PlayerNames.Entry e : PlayerNames.search(q, 5)) {
                Runnable open = () -> phone.replace(new ChatApp(Conv.direct(e.uuid()), e.name()));
                results.add(open);
                players.add(new UiKit.ListRow(UiKit.avatarOf(e.name(), false), Component.literal(e.name()),
                        Component.translatable(e.online() ? "smartphone.messages.online" : "smartphone.messages.offline"),
                        Component.literal("✉"), UiKit.BLUE, open));
            }
            section(rows, "smartphone.search.players", players);
            // Waypoints
            List<UiKit.Row> places = new ArrayList<>();
            for (S2C.WaypointEntry wp : ClientPhoneState.waypoints) {
                if (!matches(wp.name(), q)) continue;
                Runnable go = () -> {
                    ClientPhoneState.navigationTarget = wp.id();
                    phone.replace(new MapApp());
                };
                results.add(go);
                places.add(new UiKit.ListRow(null, Component.literal(wp.name()),
                        Component.literal(wp.x() + ", " + wp.y() + ", " + wp.z()), Component.translatable("smartphone.search.navigate"), UiKit.BLUE, go));
            }
            section(rows, "smartphone.search.waypoints", places);
            // Parkour
            List<UiKit.Row> courses = new ArrayList<>();
            if (ClientPhoneState.parkour != null) {
                for (S2C.ParkourCourse c : ClientPhoneState.parkour.courses()) {
                    if (!matches(c.display(), q) && !matches(c.name(), q)) continue;
                    Runnable open = () -> phone.replace(new ParkourCourseApp(c));
                    results.add(open);
                    courses.add(new UiKit.ListRow(null, Component.literal(c.display()),
                            Component.literal(c.myBest() > 0 ? ParkourApp.time(c.myBest()) : "–"), Component.literal("›"), UiKit.TEXT_3, open));
                }
            }
            section(rows, "smartphone.search.parkour", courses);
            // Structures: the nearest of each matching kind
            List<UiKit.Row> structs = new ArrayList<>();
            if (mc.player != null) {
                String dimNow = mc.level.dimension().identifier().toString();
                java.util.Map<String, S2C.StructureEntry> nearest = new java.util.LinkedHashMap<>();
                for (var e : nl.smartphonemod.client.worldmap.WorldStructures.all(dimNow)) {
                    String fam = nl.smartphonemod.worldmap.StructureTypes.family(e.type());
                    String name = nl.smartphonemod.client.worldmap.WorldStructures.name(fam);
                    if (!matches(name, q) && !matches(fam, q)) continue;
                    var cur = nearest.get(fam);
                    if (cur == null || dist(e) < dist(cur)) nearest.put(fam, e);
                }
                for (var e : nearest.values()) {
                    Runnable go = () -> {
                        ClientPhoneState.adhocTarget = new S2C.WaypointEntry(-1, nl.smartphonemod.client.worldmap.WorldStructures.variantName(e.type()),
                                mc.level.dimension().identifier().toString(), e.x(), 64, e.z());
                        ClientPhoneState.navigationTarget = -1;
                        phone.replace(new MapApp());
                    };
                    results.add(go);
                    structs.add(new UiKit.ListRow((g, x, y, size) -> nl.smartphonemod.client.worldmap.WorldMapWidget.icon(g, e.type(), x + size / 2, y + size / 2, e.status() == 1, false),
                            Component.literal(nl.smartphonemod.client.worldmap.WorldStructures.name(nl.smartphonemod.worldmap.StructureTypes.family(e.type()))),
                            Component.literal((int) dist(e) + " m · X " + e.x() + " Z " + e.z()), Component.translatable("smartphone.search.navigate"), UiKit.BLUE, go));
                }
            }
            section(rows, "smartphone.search.structures", structs);
            // Notes
            List<UiKit.Row> notes = new ArrayList<>();
            for (var n : nl.smartphonemod.client.notes.Notes.all()) {
                if (n.text.isBlank() || !matches(n.text, q)) continue;
                Runnable open = () -> phone.replace(new NoteEditApp(n.id, false));
                results.add(open);
                int color = n.argb();
                notes.add(new UiKit.ListRow((g, x, y, size) -> UiKit.roundRect(g, x, y, size, size, 3, color),
                        Component.literal(n.title()), Component.literal(n.rest()), Component.literal("›"), UiKit.TEXT_3, open));
                if (notes.size() >= 5) break;
            }
            section(rows, "smartphone.search.notes", notes);
            if (rows.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.search.none", text("q")), 0xD8FFFFFF));
        } else {
            rows.add(UiKit.textRow(Component.translatable("smartphone.search.empty"), 0xD8FFFFFF));
        }
        list.rows(rows);
    }

    private final List<Runnable> results = new ArrayList<>();

    private double dist(S2C.StructureEntry e) {
        return mc.player == null ? 0 : Math.hypot(e.x() - mc.player.getX(), e.z() - mc.player.getZ());
    }

    private void section(List<UiKit.Row> rows, String key, List<UiKit.Row> items) {
        if (items.isEmpty()) return;
        rows.add(UiKit.headerRow(Component.translatable(key)));
        rows.addAll(items);
    }

    /** Enter opens the first result. */
    private void openFirst() {
        if (!results.isEmpty()) results.get(0).run();
    }

    @Override
    protected void tick() {
        if (!text("q").toLowerCase(Locale.ROOT).equals(shownQuery)) phone.refresh();
    }

    @Override
    protected void onUpdate(nl.smartphonemod.client.phone.PhoneScreen.Update update) {
        if (update == nl.smartphonemod.client.phone.PhoneScreen.Update.MAP || update == nl.smartphonemod.client.phone.PhoneScreen.Update.WORLDMAP_STRUCTURES || update == nl.smartphonemod.client.phone.PhoneScreen.Update.CONTACTS || update == nl.smartphonemod.client.phone.PhoneScreen.Update.PARKOUR) phone.refresh();
    }
}
