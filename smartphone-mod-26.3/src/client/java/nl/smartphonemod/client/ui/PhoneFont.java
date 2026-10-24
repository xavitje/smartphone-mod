package nl.smartphonemod.client.ui;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.client.ClientConfig;
import nl.smartphonemod.client.phone.PhoneScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.FontDescription;

/**
 * The phone's own sharp font (Figtree). While the phone is open, Minecraft's default font is swapped for it (see
 * FontMixin), so every width calculation and every line of text in the phone uses the same font without touching each
 * widget. "Klassiek" in Settings turns this off.
 */
public final class PhoneFont {
    private PhoneFont() {}

    public static final FontDescription REGULAR = new FontDescription.Resource(SmartphoneMod.id("phone"));
    public static final FontDescription BOLD = new FontDescription.Resource(SmartphoneMod.id("phone_bold"));
    private static int forced;

    /** Bold text: the real bold cut of the phone font, or Minecraft's fake bold in the classic font. */
    public static net.minecraft.network.chat.MutableComponent bold(net.minecraft.network.chat.Component c) {
        return ClientConfig.get().classicFont ? c.copy().withStyle(net.minecraft.ChatFormatting.BOLD)
                : c.copy().withStyle(s -> s.withFont(BOLD));
    }

    /** Whether text drawn right now should use the phone font. */
    public static boolean active() {
        if (ClientConfig.get().classicFont) return false;
        return forced > 0 || Minecraft.getInstance().gui.screen() instanceof PhoneScreen;
    }

    /** For phone UI drawn outside the phone screen (notification cards). */
    public static void push() {
        forced++;
    }

    public static void pop() {
        forced = Math.max(0, forced - 1);
    }
}
