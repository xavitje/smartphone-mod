package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.ClientConfig;
import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;

/** Control center (tap the battery in the status bar): quick switches, volume and shortcuts. */
public class ControlCenterApp extends PhoneApp {
    private boolean requested;

    @Override
    public String id() {
        return "control";
    }

    @Override
    protected boolean wallpaper() {
        return true;
    }

    private int unit() {
        return (w - 3 * 5) / 4;
    }

    /** A tile: frosted, or white/coloured when "on". */
    private UiKit.Canvas tile(int cols, int rows, boolean on, int onColor, String icon, Component title, Component sub, Runnable click) {
        int u = unit();
        int tw = cols * u + (cols - 1) * 5, th = rows * u + (rows - 1) * 5;
        UiKit.Canvas c = new UiKit.Canvas(tw, th, (g, x, y, cw, ch, hovered, mx, my) -> {
            int bg = on ? onColor : (hovered ? 0x55FFFFFF : 0x38FFFFFF);
            UiKit.roundRect(g, x, y, cw, ch, 9, bg);
            int fg = on && UiKit.onColor(onColor) == UiKit.BLACK ? 0xFF111111 : 0xFFFFFFFF;
            boolean compact = title == null;
            if (compact) {
                drawIcon(g, icon, x + cw / 2f, y + ch / 2f, 1.6f, fg);
                return;
            }
            boolean wide = rows == 1; // icon on the left, text beside it
            int tx = wide ? x + 24 : x + 7;
            if (wide) drawIcon(g, icon, x + 13, y + ch / 2f, 1.4f, fg);
            else drawIcon(g, icon, x + 13, y + 13, 1.4f, fg);
            int maxW = cw - (tx - x) - 5;
            int ty = sub == null ? y + (ch - 8) / 2 : (wide ? y + ch / 2 - 9 : y + ch - 23);
            g.text(UiKit.font(), PhoneFont.bold(Component.literal(UiKit.ellipsize(title.getString(), maxW))), tx, ty, fg, false);
            if (sub != null) {
                g.pose().pushMatrix();
                g.pose().translate(tx, ty + 11);
                g.pose().scale(0.8f, 0.8f);
                g.text(UiKit.font(), UiKit.ellipsize(sub.getString(), (int) (maxW / 0.8f)), 0, 0, (fg & 0xFFFFFF) | 0xC8000000, false);
                g.pose().popMatrix();
            }
        });
        c.onClick(click);
        return c;
    }

    /** Marker for the flashlight tile: drawn as a little torch instead of a character. */
    private static final String FLASH = "\u0000flash";

    /** A symbol centred on (cx, cy), scaled up. */
    private static void drawIcon(GuiGraphicsExtractor g, String icon, float cx, float cy, float scale, int color) {
        if (FLASH.equals(icon)) { // head, neck, body and the button of a flashlight, pointing up
            int x = Math.round(cx), y = Math.round(cy);
            g.fill(x - 4, y - 7, x + 4, y - 4, color);
            g.fill(x - 3, y - 4, x + 3, y - 2, color);
            g.fill(x - 2, y - 2, x + 2, y + 8, color);
            g.fill(x - 1, y + 1, x + 1, y + 3, (color & 0xFFFFFF) == 0xFFFFFF ? 0xFF8E8E93 : 0xFFFFFFFF);
            return;
        }
        int iw = UiKit.font().width(icon);
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(scale, scale);
        g.text(UiKit.font(), icon, -iw / 2, -4, color, false);
        g.pose().popMatrix();
    }

    /** Vertical volume slider for a Minecraft sound category: click or drag. */
    private UiKit.Widget slider(SoundSource source, Component name) {
        int u = unit();
        return new UiKit.VSlider(u, 2 * u + 5, name, () -> mc.options.getSoundSourceOptionInstance(source).get().floatValue(),
                v -> mc.options.getSoundSourceOptionInstance(source).set((double) v));
    }

    @Override
    protected void build(LinearLayout col) {
        if (!requested) {
            requested = true;
            ClientPlayNetworking.send(C2S.MapRequest.INSTANCE); // waypoints for the navigation tile
        }
        ClientConfig cfg = ClientConfig.get();
        header(col, Component.translatable("smartphone.control.title"), null);

        // Row 1+2: navigation (2x2) | theme, sound / do not disturb, camera
        S2C.WaypointEntry target = ClientPhoneState.waypoints.stream().filter(wp -> wp.id() == ClientPhoneState.navigationTarget).findFirst().orElse(null);
        Component navSub;
        if (target != null && mc.player != null) {
            int dist = (int) Math.round(Math.sqrt(mc.player.distanceToSqr(target.x() + 0.5, mc.player.getY(), target.z() + 0.5)));
            navSub = Component.literal(target.name() + " · " + dist + " m");
        } else {
            navSub = Component.translatable("smartphone.control.nav.none");
        }
        LinearLayout top = LinearLayout.horizontal().spacing(5);
        top.addChild(tile(2, 2, target != null, UiKit.BLUE, "⌖", Component.translatable("smartphone.control.nav"), navSub,
                () -> phone.replace(new MapApp())));
        LinearLayout right = LinearLayout.vertical().spacing(5);
        LinearLayout r1 = LinearLayout.horizontal().spacing(5);
        String[] themes = {"smartphone.settings.theme.dark", "smartphone.settings.theme.light", "smartphone.settings.theme.auto"};
        r1.addChild(tile(1, 1, cfg.theme == 1, 0xFFFFFFFF, cfg.theme == 0 ? "☾" : cfg.theme == 1 ? "☀" : "◐", null, null, () -> {
            cfg.theme = (cfg.theme + 1) % 3;
            ClientConfig.save();
            ClientConfig.updateTheme();
            phone.refresh();
        }));
        r1.addChild(tile(1, 1, cfg.ringtone, 0xFF2EE6C8, cfg.ringtone ? "♪" : "–", null, null, () -> {
            cfg.ringtone = !cfg.ringtone;
            ClientConfig.save();
            phone.refresh();
        }));
        LinearLayout r2 = LinearLayout.horizontal().spacing(5);
        r2.addChild(tile(1, 1, cfg.doNotDisturb, 0xFF5E5CE6, "☽", null, null, () -> {
            cfg.doNotDisturb = !cfg.doNotDisturb;
            ClientConfig.save();
            phone.refresh();
        }));
        r2.addChild(tile(1, 1, ClientPhoneState.flashlight, 0xFFFFFFFF, FLASH, null, null, () -> {
            ClientPhoneState.flashlight = !ClientPhoneState.flashlight;
            ClientPlayNetworking.send(new C2S.Flashlight(ClientPhoneState.flashlight));
            UiKit.click();
            phone.refresh();
        }));
        right.addChild(r1);
        right.addChild(r2);
        top.addChild(right);
        col.addChild(top);

        // Row 3+4: visibility / quick pay (2x1 each) | music, sound sliders (1x2)
        LinearLayout mid = LinearLayout.horizontal().spacing(5);
        LinearLayout left = LinearLayout.vertical().spacing(5);
        int mode = ClientPhoneState.gpsMode;
        String[] modes = {"smartphone.privacy.nobody", "smartphone.privacy.friends", "smartphone.privacy.everyone"};
        left.addChild(tile(2, 1, mode == 2, UiKit.GREEN, "◎", Component.translatable("smartphone.control.visible"),
                Component.translatable(modes[Math.max(0, Math.min(2, mode))]), () -> {
                    ClientPhoneState.gpsMode = (ClientPhoneState.gpsMode + 1) % 3;
                    ClientPlayNetworking.send(new C2S.GpsMode(ClientPhoneState.gpsMode));
                    phone.refresh();
                }));
        left.addChild(tile(2, 1, false, 0, "◆", Component.translatable("smartphone.control.pay"),
                Component.translatable("smartphone.control.pay.sub"), () -> phone.replace(new BankApp())));
        mid.addChild(left);
        mid.addChild(slider(SoundSource.MUSIC, Component.translatable("smartphone.control.music")));
        mid.addChild(slider(SoundSource.MASTER, Component.translatable("smartphone.control.volume")));
        col.addChild(mid);

        // Row 5: SOS
        LinearLayout bottomRow = LinearLayout.horizontal().spacing(5);
        bottomRow.addChild(tile(2, 1, false, 0, "⇲", Component.translatable("smartphone.control.walk"),
                Component.translatable("smartphone.control.walk.sub"), () -> {
                    phone.back(); // leave the Control Center so the small phone shows the app you were in
                    nl.smartphonemod.client.WalkMode.minimize(phone);
                }));
        bottomRow.addChild(tile(2, 1, true, UiKit.RED, "!", Component.translatable("smartphone.control.sos"),
                Component.translatable("smartphone.control.sos.sub"), () -> phone.replace(new EmergencyApp())));
        col.addChild(bottomRow);
        if (h >= 245) // only when there is room (small screens / high GUI scale)
            col.addChild(new UiKit.Label(Component.translatable("smartphone.control.hint"), 0xC8FFFFFF, w).scale(0.75f), s -> s.paddingTop(2));
    }

    @Override
    protected void onUpdate(nl.smartphonemod.client.phone.PhoneScreen.Update update) {
        if (update == nl.smartphonemod.client.phone.PhoneScreen.Update.MAP) phone.refresh();
    }

    @Override
    protected void underlay(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.fill(phone.appX() - 6, phone.appY() - 20, phone.appX() + w + 6, phone.appY() + h + 20, 0x66000000);
    }
}
