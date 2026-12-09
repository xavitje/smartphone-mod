package nl.smartphonemod.client;

import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.registry.ModItems;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Walk mode: the phone shrinks to a corner of the screen and stays live (chat, map, navigation) while you walk, build
 * or do parkour. Hold the phone key inside the phone (or use the Control Center tile) to shrink it; press the key to
 * make it big again, hold it to put the phone away.
 */
public final class WalkMode {
    private static PhoneScreen phone;
    private static long since;
    /** The key that minimized the phone may still be held down: ignore it until it is let go. */
    private static boolean waitRelease;
    private static int held;

    private WalkMode() {}

    public static boolean active() {
        return phone != null;
    }

    public static PhoneScreen phone() {
        return phone;
    }

    /** Shrinks an open phone to the corner. */
    public static void minimize(PhoneScreen screen) {
        Minecraft mc = Minecraft.getInstance();
        phone = screen;
        since = System.currentTimeMillis();
        waitRelease = true;
        held = 0;
        screen.setMinimized(true);
        mc.gui.setScreen(null); // keeps the apps running (see PhoneScreen#removed)
    }

    /** Back to the full phone. */
    public static void expand() {
        PhoneScreen p = phone;
        if (p == null) return;
        phone = null;
        p.setMinimized(false);
        Minecraft.getInstance().gui.setScreen(p);
    }

    /** Puts the phone away entirely. */
    public static void close() {
        PhoneScreen p = phone;
        if (p == null) return;
        phone = null;
        p.setMinimized(false);
        p.removed(); // remembers where you were and closes the apps, like closing the phone normally
    }

    public static void tick(Minecraft mc) {
        if (phone == null) return;
        if (mc.player == null || mc.level == null || !hasPhone(mc)) {
            close();
            return;
        }
        // The key: tap = big again, hold = put away. While minimized the key is read here (no screen is open).
        boolean down = PhoneKeys.OPEN.isDown();
        while (PhoneKeys.OPEN.consumeClick()) { /* handled by down/up below */ }
        if (waitRelease) {
            if (!down) waitRelease = false;
        } else if (down) {
            if (++held == 8) {
                close();
                return;
            }
        } else if (held > 0) {
            boolean tap = held < 8;
            held = 0;
            if (tap) {
                expand();
                return;
            }
        }
        if (mc.gui.screen() == null) phone.tick();
    }

    private static boolean hasPhone(Minecraft mc) {
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(ModItems.SMARTPHONE)) return true;
        return false;
    }

    /** Draws the small phone in the bottom-right corner. */
    public static void render(GuiGraphicsExtractor g) {
        DeltaTracker delta = g.deltaTracker();
        Minecraft mc = Minecraft.getInstance();
        if (phone == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) return;
        int sw = g.guiWidth(), sh = g.guiHeight();
        if (phone.width != sw || phone.height != sh) phone.init(sw, sh);
        float scale = Math.min(0.62f, sh * 0.5f / phone.phoneH());
        float slide = Math.min(1, (System.currentTimeMillis() - since) / 220f);
        slide = 1 - (1 - slide) * (1 - slide) * (1 - slide);
        int w = Math.round(phone.phoneW() * scale), h = Math.round(phone.phoneH() * scale);
        float x = sw - w - 6, y = sh - h - 6 + (1 - slide) * (h + 10);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.pose().translate(-phone.phoneX(), -phone.phoneY());
        PhoneFont.push();
        try {
            phone.extractMini(g, delta.getGameTimeDeltaPartialTick(false));
        } finally {
            PhoneFont.pop();
        }
        g.pose().popMatrix();
        // hint above the phone, shown for a few seconds
        if (System.currentTimeMillis() - since < 4000) {
            Component hint = Component.translatable("smartphone.walk.hint", PhoneKeys.OPEN.getTranslatedKeyMessage());
            int tw = mc.font.width(hint);
            g.text(mc.font, hint, Math.max(2, sw - 6 - tw), (int) y - 11, 0xFFFFFFFF, true);
        }
    }
}
