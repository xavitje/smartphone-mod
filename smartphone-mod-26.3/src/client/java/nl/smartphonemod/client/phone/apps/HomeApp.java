package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.client.ClientConfig;
import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.ui.UiKit;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.layouts.SpacerElement;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Home screen: date & time widget, app grid and a dock, on the chosen wallpaper. */
public class HomeApp extends PhoneApp {
    private record AppDef(String id, String nameKey, Supplier<PhoneApp> factory) {}

    private static final List<AppDef> GRID = List.of(
            new AppDef("blockgram", "smartphone.app.blockgram", BlockgramApp::new),
            new AppDef("market", "smartphone.app.market", MarketApp::new),
            new AppDef("jobs", "smartphone.app.jobs", JobsApp::new),
            new AppDef("photos", "smartphone.app.photos", () -> new PhotosApp(false)),
            new AppDef("calls", "smartphone.app.calls", CallsApp::new),
            new AppDef("clock", "smartphone.app.clock", ClockApp::new),
            new AppDef("notes", "smartphone.app.notes", NotesApp::new),
            new AppDef("calculator", "smartphone.app.calculator", CalculatorApp::new),
            new AppDef("storage", "smartphone.app.storage", StorageApp::new),
            new AppDef("parkour", "smartphone.app.parkour", ParkourApp::new),
            new AppDef("cctv", "smartphone.app.cctv", CctvApp::new),
            new AppDef("smarthome", "smartphone.app.smarthome", SmartHomeApp::new),
            new AppDef("settings", "smartphone.app.settings", SettingsApp::new),
            new AppDef("emergency", "smartphone.app.emergency", EmergencyApp::new));
    private static final List<AppDef> DOCK = List.of(
            new AppDef("messages", "smartphone.app.messages", MessagesApp::new),
            new AppDef("bank", "smartphone.app.bank", BankApp::new),
            new AppDef("map", "smartphone.app.map", MapApp::new),
            new AppDef("camera", "smartphone.app.camera", CameraApp::new));

    private static final int ICON = 28;

    /** Ids of all apps on the home screen and dock (for search). */
    public static List<String> appIds() {
        List<String> out = new java.util.ArrayList<>();
        GRID.forEach(d -> out.add(d.id()));
        DOCK.forEach(d -> out.add(d.id()));
        return out;
    }

    /** Creates an app by id (used when a notification banner is tapped). */
    public static PhoneApp create(String id) {
        for (AppDef d : GRID) if (d.id().equals(id)) return d.factory().get();
        for (AppDef d : DOCK) if (d.id().equals(id)) return d.factory().get();
        return null;
    }

    @Override
    public String id() {
        return "home";
    }

    @Override
    protected boolean wallpaper() {
        return true;
    }

    private static Identifier icon(String id) {
        return SmartphoneMod.id("textures/gui/app/" + id + ".png");
    }

    /** Which page of the home screen is showing (kept while the game runs). */
    private static int page;
    private static final int PAGES = 2;
    private boolean requested;

    /** Page 1: widgets and the most used apps. Page 2: the other apps. */
    private static final List<String> PAGE_ONE = List.of("market", "photos", "calls", "parkour");

    @Override
    protected void build(LinearLayout col) {
        col.addChild(SpacerElement.width(w));
        if (!requested) {
            requested = true; // fresh numbers for the widgets
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(nl.smartphonemod.network.C2S.BankRequest.INSTANCE);
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(nl.smartphonemod.network.C2S.ParkourRequest.INSTANCE);
        }
        int columns = 4;
        int gap = 2;
        tileW = (w - (columns - 1) * gap) / columns;
        icon = Math.min(ICON, tileW - 6);
        this.gap = gap;

        // Fit the page above the dock: on small screens (high GUI scale) drop the least important parts first.
        int avail = h - bottomHeight();
        for (int compact = 0; compact <= 3; compact++) {
            LinearLayout layout = LinearLayout.vertical().spacing(4);
            buildPage(layout, compact);
            layout.arrangeElements();
            if (layout.getHeight() <= avail || compact == 3) {
                col.addChild(layout);
                return;
            }
        }
    }

    /** Height of the dots and dock below the page (see {@link #buildBottom}), plus the gap above them. */
    private int bottomHeight() {
        return 8 + 4 + tile(DOCK.get(0), false).getHeight() + 6 + 4;
    }

    /**
     * Builds the current page. {@code compact}: 0 = everything, 1 = without the nearby widget,
     * 2 = also a smaller clock, 3 = also without the date and search bar (typing on the home screen still searches).
     */
    private void buildPage(LinearLayout col, int compact) {
        int columns = 4;
        List<AppDef> grid = GRID.stream().filter(d -> !d.id().equals("cctv") || ClientPhoneState.cctvView).toList();
        List<AppDef> shown;
        if (page == 0) {
            // Clock and date, compact.
            col.addChild(new UiKit.LiveLabel(() -> Component.literal(LocalDateTime.now().format(
                            DateTimeFormatter.ofPattern(ClientConfig.get().use24h ? "H:mm" : "h:mm"))), UiKit.WHITE, w)
                    .centered().scale(compact >= 2 ? 1.9f : 2.6f), s -> s.paddingTop(compact >= 2 ? 1 : 4));
            if (compact < 3) {
            long day = mc.level == null ? 0 : mc.level.getOverworldClockTime() / 24000L + 1;
            col.addChild(new UiKit.LiveLabel(() -> Component.literal(LocalDateTime.now().format(
                            DateTimeFormatter.ofPattern("EEEE d MMMM", locale())) + " · ").append(Component.translatable("smartphone.home.day", day)),
                    0xE6FFFFFF, w).centered().scale(0.85f), s -> s.paddingBottom(4));
            UiKit.Canvas search = new UiKit.Canvas(w, 14, (g, x, y, cw, ch, hovered, mx, my) -> {
                UiKit.roundRect(g, x, y, cw, ch, 7, hovered ? 0x55FFFFFF : 0x38FFFFFF);
                String s = "⌕ " + Component.translatable("smartphone.search.title").getString();
                g.text(UiKit.font(), s, x + (cw - UiKit.font().width(s)) / 2, y + 3, 0xE6FFFFFF, false);
            });
            search.onClick(() -> phone.open(new SearchApp()));
            col.addChild(search, s -> s.paddingBottom(6));
            }
            int half = (w - 4) / 2;
            LinearLayout widgets = LinearLayout.horizontal().spacing(4);
            widgets.addChild(HomeWidgets.bank(half, () -> phone.open(new BankApp())));
            widgets.addChild(HomeWidgets.parkour(half, () -> phone.open(new ParkourApp())));
            col.addChild(widgets);
            if (compact == 0) col.addChild(HomeWidgets.nearby(w, () -> phone.open(new MapApp())), s -> s.paddingBottom(6));
            else col.addChild(SpacerElement.height(2));
            shown = grid.stream().filter(d -> PAGE_ONE.contains(d.id())).toList();
        } else {
            col.addChild(new UiKit.Label(Component.translatable("smartphone.home.more_apps"), 0xE6FFFFFF, w).scale(0.85f),
                    s -> s.paddingTop(6).paddingBottom(4));
            shown = grid.stream().filter(d -> !PAGE_ONE.contains(d.id())).toList();
        }
        for (int i = 0; i < shown.size(); i += columns) {
            LinearLayout row = LinearLayout.horizontal().spacing(gap);
            for (int j = i; j < Math.min(shown.size(), i + columns); j++) row.addChild(tile(shown.get(j), true));
            col.addChild(row, s -> s.paddingBottom(4));
        }
    }

    /** Page dots above the dock; click one, scroll the mouse wheel or use ← → to change page. */
    private UiKit.Canvas dots() {
        UiKit.Canvas c = new UiKit.Canvas(w, 8, (g, x, y, cw, ch, hovered, mx, my) -> {
            int total = PAGES * 6 + (PAGES - 1) * 4, sx = x + (cw - total) / 2;
            for (int i = 0; i < PAGES; i++) UiKit.circle(g, sx + i * 10 + 3, y + 4, 2, i == page ? 0xFFFFFFFF : 0x66FFFFFF);
        });
        c.onClick(() -> setPage((page + 1) % PAGES));
        return c;
    }

    private void setPage(int p) {
        p = Math.max(0, Math.min(PAGES - 1, p));
        if (p == page) return;
        page = p;
        UiKit.click();
        phone.refresh();
    }

    @Override
    public boolean scrolled(double dx, double dy) {
        double d = Math.abs(dx) > Math.abs(dy) ? -dx : -dy;
        if (d > 0) setPage(page + 1);
        else if (d < 0) setPage(page - 1);
        return true;
    }

    /** Start typing on the home screen to search. */
    @Override
    protected boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        int cp = event.codepoint();
        if (!Character.isLetterOrDigit(cp)) return false;
        phone.open(new SearchApp(new String(Character.toChars(cp))));
        return true;
    }

    @Override
    protected boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT) {
            setPage(page + 1);
            return true;
        }
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT) {
            setPage(page - 1);
            return true;
        }
        return false;
    }

    private int gap = 2, tileW = 36, icon = ICON;

    /** The dock sits at the bottom of the screen. */
    @Override
    protected void buildBottom(LinearLayout bottom) {
        bottom.addChild(dots(), s -> s.paddingBottom(4));
        LinearLayout dock = LinearLayout.horizontal().spacing(gap);
        for (AppDef d : DOCK) dock.addChild(tile(d, false));
        bottom.addChild(dock, s -> s.paddingBottom(6));
        lastDock = dock;
    }

    private LinearLayout lastDock;

    private UiKit.AppTile tile(AppDef def, boolean label) {
        int badge = "messages".equals(def.id()) ? ClientPhoneState.unread
                : "bank".equals(def.id()) ? (int) ClientPhoneState.requests.stream().filter(r -> r.incoming()).count()
                : "blockgram".equals(def.id()) ? ClientPhoneState.gramNews : 0;
        return new UiKit.AppTile(tileW, icon(def.id()), Component.translatable(def.nameKey()), badge, icon, label,
                () -> phone.open(def.factory().get()));
    }

    @Override
    protected void underlay(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (lastDock == null) return;
        // Frosted dock panel behind the four dock icons.
        int x = lastDock.getX() - 5, y = lastDock.getY() - 4;
        UiKit.roundRect(g, x, y, lastDock.getWidth() + 10, lastDock.getHeight() + 8, 12, 0x55FFFFFF);
    }

    public static Locale locale() {
        String code = net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected();
        return code.startsWith("nl") ? Locale.forLanguageTag("nl-NL") : Locale.ENGLISH;
    }

    @Override
    protected void onUpdate(nl.smartphonemod.client.phone.PhoneScreen.Update update) {
        if (update == nl.smartphonemod.client.phone.PhoneScreen.Update.POSITIONS) return;
        phone.refresh();
    }
}
