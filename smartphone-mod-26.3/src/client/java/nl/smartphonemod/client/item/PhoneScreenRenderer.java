package nl.smartphonemod.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.client.ClientConfig;
import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.hud.Notifications;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.network.S2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Draws the phone's screen on the item: a lock screen for your own phone, a soft glow for someone else's. */
public final class PhoneScreenRenderer implements SpecialModelRenderer<PhoneScreenRenderer.Screen> {
    public static final PhoneScreenRenderer INSTANCE = new PhoneScreenRenderer();
    private static final int FULL_BRIGHT = 15728880;

    /** The glass on the model's front (south) face, in model pixels. */
    static final float X0 = 4.5f + 7 / 16f, X1 = 11.5f - 7 / 16f, Y0 = 1 + 14 / 16f, Y1 = 15 - 14 / 16f, Z = 8.5f + 0.01f;
    private static final float W = X1 - X0;

    /** What to show. {@code glow}: 0 = lock screen, 1 = someone using their phone, 2 = someone's camera. */
    public record Screen(int glow, String wallpaper, String time, String date, List<String[]> cards, String nav, int unread) {
        static Screen glow(int use) {
            return new Screen(use, ClientConfig.get().wallpaper, "", "", List.of(), "", 0);
        }

        static Screen lock(Minecraft mc) {
            LocalDateTime now = LocalDateTime.now();
            String time = now.format(DateTimeFormatter.ofPattern(ClientConfig.get().use24h ? "H:mm" : "h:mm"));
            Locale locale = Locale.forLanguageTag(mc.options.languageCode.replace('_', '-'));
            String date = now.format(DateTimeFormatter.ofPattern("EEE d MMM", locale));
            List<String[]> cards = new ArrayList<>();
            long cutoff = System.currentTimeMillis() - 30 * 60_000L;
            for (Notifications.Note n : Notifications.HISTORY) {
                if (n.time() < cutoff || cards.size() == 3) break;
                cards.add(new String[]{n.app(), n.title().getString(), n.body().getString()});
            }
            return new Screen(0, ClientConfig.get().wallpaper, time, date, cards, navLine(mc), ClientPhoneState.unread);
        }

        private static String navLine(Minecraft mc) {
            long target = ClientPhoneState.navigationTarget;
            if (target == 0 || mc.player == null) return "";
            S2C.WaypointEntry wp = target == -1 ? ClientPhoneState.adhocTarget
                    : ClientPhoneState.waypoints.stream().filter(w -> w.id() == target).findFirst().orElse(null);
            if (wp == null) return "";
            double dx = wp.x() + 0.5 - mc.player.getX(), dz = wp.z() + 0.5 - mc.player.getZ();
            return wp.name() + " · " + (int) Math.sqrt(dx * dx + dz * dz) + " m";
        }
    }

    @Override
    public void submit(@Nullable Screen s, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        if (s == null) return;
        Identifier wp = SmartphoneMod.id("textures/gui/wallpaper/" + s.wallpaper() + ".png");
        int tint = s.glow() == 2 ? 0xFF9AA6B4 : s.glow() == 1 ? 0xFFD8DCE6 : 0xFFFFFFFF;
        quadTextured(pose, out, wp, X0, Y0, X1, Y1, Z, tint);
        if (s.glow() == 2) { // camera: a viewfinder look, darker with a white frame
            rect(pose, out, 0.6f, 0.6f, W - 0.6f, 0.75f, 0xCCFFFFFF);
            rect(pose, out, 0.6f, 11.5f, W - 0.6f, 11.65f, 0xCCFFFFFF);
            return;
        }
        if (s.glow() == 1) return;
        // status bar and dynamic island
        rect(pose, out, W / 2 - 0.8f, 0.35f, W / 2 + 0.8f, 0.8f, 0xFF000000);
        text(pose, out, PhoneFont.bold(Component.literal(s.time())), W / 2, 1.6f, 0.17f, 0xFFFFFFFF, true);
        text(pose, out, Component.literal(s.date()), W / 2, 3.15f, 0.06f, 0xE6FFFFFF, true);
        float y = 4.0f;
        for (String[] c : s.cards()) {
            rect(pose, out, 0.35f, y, W - 0.35f, y + 1.35f, 0x99202228);
            text(pose, out, PhoneFont.bold(Component.literal(fit(c[1], 70))), 0.6f, y + 0.18f, 0.055f, 0xFFFFFFFF, false);
            text(pose, out, Component.literal(fit(c[2], 78)), 0.6f, y + 0.74f, 0.05f, 0xD8FFFFFF, false);
            y += 1.55f;
        }
        if (s.cards().isEmpty() && s.unread() > 0) {
            rect(pose, out, 0.35f, y, W - 0.35f, y + 1.0f, 0x99202228);
            text(pose, out, Component.translatable("smartphone.lock.unread", s.unread()), W / 2, y + 0.3f, 0.055f, 0xFFFFFFFF, true);
        }
        if (!s.nav().isEmpty()) {
            rect(pose, out, 0.5f, 9.6f, W - 0.5f, 10.6f, 0xCC0A84FF);
            text(pose, out, Component.literal("⌖ " + fit(s.nav(), 80)), W / 2, 9.85f, 0.055f, 0xFFFFFFFF, true);
        }
        rect(pose, out, W / 2 - 1.2f, 11.75f, W / 2 + 1.2f, 11.9f, 0xCCFFFFFF); // home indicator
    }

    private static String fit(String s, int maxWidth) {
        Font font = Minecraft.getInstance().font;
        if (font.width(s) <= maxWidth) return s;
        while (!s.isEmpty() && font.width(s + "…") > maxWidth) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    /** Text with its top at {@code top} model pixels below the screen's top edge; {@code size} = model pixels per font unit. */
    private static void text(PoseStack pose, SubmitNodeCollector out, Component text, float x, float top, float size, int color, boolean centered) {
        Component c = text.copy().withStyle(st -> st.getFont().equals(net.minecraft.network.chat.FontDescription.DEFAULT) ? st.withFont(PhoneFont.REGULAR) : st);
        float w = centered ? Minecraft.getInstance().font.width(c) * size / 2 : 0;
        pose.pushPose();
        pose.translate((X0 + x - w) / 16f, (Y1 - top) / 16f, (Z + 0.02f) / 16f);
        pose.scale(size / 16f, -size / 16f, size / 16f);
        out.submitText(pose, 0, 0, c.getVisualOrderText(), false, Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT, color, 0, 0);
        pose.popPose();
    }

    /** Filled rectangle in screen-local model pixels (x from the left, y down from the top). */
    private static void rect(PoseStack pose, SubmitNodeCollector out, float x0, float y0, float x1, float y1, int color) {
        pose.pushPose();
        pose.translate((X0 + x0) / 16f, (Y1 - y0) / 16f, (Z + 0.01f) / 16f);
        pose.scale(1 / 128f, -1 / 128f, 1 / 128f);
        out.submitTextBackground(pose, 0, 0, (x1 - x0) * 8, (y1 - y0) * 8, color, Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT);
        pose.popPose();
    }

    private static void quadTextured(PoseStack pose, SubmitNodeCollector out, Identifier tex, float x0, float y0, float x1, float y1, float z, int color) {
        out.submitCustomGeometry(pose, RenderTypes.text(tex), (p, vc) -> {
            float a = x0 / 16, b = x1 / 16, c = y0 / 16, d = y1 / 16, zz = z / 16;
            vc.addVertex(p, a, c, zz).setColor(color).setUv(0, 1).setLight(FULL_BRIGHT);
            vc.addVertex(p, b, c, zz).setColor(color).setUv(1, 1).setLight(FULL_BRIGHT);
            vc.addVertex(p, b, d, zz).setColor(color).setUv(1, 0).setLight(FULL_BRIGHT);
            vc.addVertex(p, a, d, zz).setColor(color).setUv(0, 0).setLight(FULL_BRIGHT);
        });
    }

    @Override
    public void getExtents(Consumer<Vector3fc> output) {
        output.accept(new Vector3f(X0 / 16, Y0 / 16, Z / 16));
        output.accept(new Vector3f(X1 / 16, Y1 / 16, Z / 16));
    }

    @Override
    public @Nullable Screen extractArgument(ItemStack stack) {
        return null; // filled in by PhoneScreenModel, which knows the holder
    }
}
