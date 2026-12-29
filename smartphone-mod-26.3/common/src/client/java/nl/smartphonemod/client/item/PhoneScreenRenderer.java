package nl.smartphonemod.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.client.ClientConfig;
import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.ShaderCompat;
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
    /** A shader pack is on: draw with entity render types and plain text, which shader packs handle in the hand pass. */
    private static boolean shaders;

    /** The glass on the model's front (south) face, in model pixels. */
    static final float X0 = 4.5f + 7 / 16f, X1 = 11.5f - 7 / 16f, Y0 = 1 + 14 / 16f, Y1 = 15 - 14 / 16f, Z = 8.5f + 0.03f;
    /** Gaps between the layers (wallpaper, panels, text), in model pixels: wide enough that shader packs don't make them flicker. */
    private static final float DZ_RECT = 0.03f, DZ_TEXT = 0.06f;
    private static final Identifier WHITE = SmartphoneMod.id("textures/misc/white.png");
    private static final float W = X1 - X0;

    /** What to show. {@code glow}: 0 = lock screen, 1 = someone using their phone, 2 = someone's camera. */
    public record Screen(int glow, String wallpaper, String time, String date, List<String[]> cards, String nav, int unread,
                         @Nullable Call call) {
        static Screen glow(int use) {
            return new Screen(use, ClientConfig.get().wallpaper, "", "", List.of(), "", 0, null);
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
            return new Screen(0, ClientConfig.get().wallpaper, time, date, cards, navLine(mc), ClientPhoneState.unread, Call.of(mc));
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

    /** A video call going on: the other side's video (if any) with their face, name and the time. */
    public record Call(@Nullable Identifier video, @Nullable Identifier skin, String name, String time) {
        static @Nullable Call of(Minecraft mc) {
            if (!nl.smartphonemod.client.call.CallClient.inCall()) return null;
            Identifier video = nl.smartphonemod.client.call.CallClient.remoteCamera() ? nl.smartphonemod.client.call.CallClient.remoteTexture() : null;
            Identifier skin = null;
            var peer = nl.smartphonemod.client.call.CallClient.peer;
            if (peer != null && mc.getConnection() != null && mc.getConnection().getPlayerInfo(peer) instanceof net.minecraft.client.multiplayer.PlayerInfo info) {
                skin = info.getSkin().body().texturePath();
            }
            String time = nl.smartphonemod.client.call.CallClient.active() ? nl.smartphonemod.client.call.CallClient.duration()
                    : Component.translatable(nl.smartphonemod.client.call.CallClient.incoming() ? "smartphone.call.incoming" : "smartphone.call.calling").getString();
            return new Call(video, skin, nl.smartphonemod.client.call.CallClient.peerName, time);
        }
    }

    @Override
    public void submit(@Nullable Screen s, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        if (s == null) return;
        shaders = ShaderCompat.shadersOn();
        if (s.call() != null) {
            drawCall(s.call(), pose, out);
            return;
        }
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
        if (shaders) { // shader packs tint text in the hand red: only a clock made of quads, then the home indicator
            pixelClock(pose, out, s.time(), 1.7f, 0.26f);
            rect(pose, out, W / 2 - 1.2f, 11.75f, W / 2 + 1.2f, 11.9f, 0xCCFFFFFF);
            return;
        }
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

    private void drawCall(Call c, PoseStack pose, SubmitNodeCollector out) {
        float H = Y1 - Y0;
        if (c.video() != null) { // cover: the video is 3:4, the glass about 1:2
            float aspect = W / H, vw = aspect / 0.75f;
            quadUv(pose, out, c.video(), X0, Y0, X1, Y1, Z, 0xFFFFFFFF, 0.5f - vw / 2, 0, 0.5f + vw / 2, 1);
        } else {
            rect(pose, out, 0, 0, W, H, 0xFF1C1C24);
        }
        if (c.skin() != null) { // their face (with the hat layer), like the front camera
            float fs = W * 0.62f, fx = X0 + (W - fs) / 2, fy = Y0 + H * 0.36f;
            quadUv(pose, out, c.skin(), fx, fy, fx + fs, fy + fs, Z + 0.015f, 0xFFFFFFFF, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f);
            quadUv(pose, out, c.skin(), fx - fs * 0.06f, fy - fs * 0.06f, fx + fs * 1.06f, fy + fs * 1.06f, Z + 0.025f, 0xFFFFFFFF,
                    40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f);
        }
        if (shaders) { // no text (see submit), just the hang-up button
            rect(pose, out, W / 2 - 0.55f, H - 1.6f, W / 2 + 0.55f, H - 0.5f, 0xFFFF453A);
            return;
        }
        rect(pose, out, 0, 0, W, 2.6f, 0x88000000);
        text(pose, out, PhoneFont.bold(Component.literal(fit(c.name(), 90))), W / 2, 0.55f, 0.075f, 0xFFFFFFFF, true);
        text(pose, out, Component.literal(c.time()), W / 2, 1.5f, 0.055f, 0xFFE5E5EA, true);
        rect(pose, out, W / 2 - 0.55f, H - 1.6f, W / 2 + 0.55f, H - 0.5f, 0xFFFF453A); // the red hang-up button
    }

    private static void quadUv(PoseStack pose, SubmitNodeCollector out, Identifier tex, float x0, float y0, float x1, float y1, float z,
                               int color, float u0, float v0, float u1, float v1) {
        // y0/y1 here are model y (up); the image's top (v0) belongs at the top (y1)
        out.submitCustomGeometry(pose, shaders ? RenderTypes.entityTranslucent(tex) : RenderTypes.text(tex), (p, vc) -> {
            float a = x0 / 16, b = x1 / 16, c = y0 / 16, d = y1 / 16, zz = z / 16;
            vertex(p, vc, a, c, zz, color, u0, v1);
            vertex(p, vc, b, c, zz, color, u1, v1);
            vertex(p, vc, b, d, zz, color, u1, v0);
            vertex(p, vc, a, d, zz, color, u0, v0);
        });
    }

    private static void vertex(PoseStack.Pose p, com.mojang.blaze3d.vertex.VertexConsumer vc, float x, float y, float z, int color, float u, float v) {
        vc.addVertex(p, x, y, z).setColor(color).setUv(u, v).setLight(FULL_BRIGHT);
        if (shaders) vc.setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setNormal(p, 0, 0, 1);
    }

    /** 3x5 pixel digits (bit 2 = left column), for drawing the clock out of quads. */
    private static final int[][] DIGITS = {
            {7, 5, 5, 5, 7}, {2, 6, 2, 2, 7}, {7, 1, 7, 4, 7}, {7, 1, 7, 1, 7}, {5, 5, 7, 1, 1},
            {7, 4, 7, 1, 7}, {7, 4, 7, 5, 7}, {7, 1, 1, 1, 1}, {7, 5, 7, 5, 7}, {7, 5, 7, 1, 7}};

    /** The time ("15:16") in pixel digits, centred, its top {@code top} model pixels below the screen's top edge. */
    private static void pixelClock(PoseStack pose, SubmitNodeCollector out, String time, float top, float px) {
        float width = 0;
        for (char ch : time.toCharArray()) width += (ch == ':' ? 2 : 4) * px;
        float x = (W - width + px) / 2;
        for (char ch : time.toCharArray()) {
            if (ch == ':') {
                rect(pose, out, x, top + px, x + px, top + 2 * px, 0xFFFFFFFF);
                rect(pose, out, x, top + 3 * px, x + px, top + 4 * px, 0xFFFFFFFF);
                x += 2 * px;
            } else if (ch >= '0' && ch <= '9') {
                int[] rows = DIGITS[ch - '0'];
                for (int r = 0; r < 5; r++) for (int c = 0; c < 3; c++) {
                    if ((rows[r] >> (2 - c) & 1) != 0) rect(pose, out, x + c * px, top + r * px, x + (c + 1) * px, top + (r + 1) * px, 0xFFFFFFFF);
                }
                x += 4 * px;
            }
        }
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
        pose.translate((X0 + x - w) / 16f, (Y1 - top) / 16f, (Z + DZ_TEXT) / 16f);
        pose.scale(size / 16f, -size / 16f, size / 16f);
        out.submitText(pose, 0, 0, c.getVisualOrderText(), false, shaders ? Font.DisplayMode.NORMAL : Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT, color, 0, 0);
        pose.popPose();
    }

    /** Filled rectangle in screen-local model pixels (x from the left, y down from the top). */
    private static void rect(PoseStack pose, SubmitNodeCollector out, float x0, float y0, float x1, float y1, int color) {
        if (shaders) { // a white quad tinted, instead of the text background (which shader packs draw in the wrong pass)
            quadUv(pose, out, WHITE, X0 + x0, Y1 - y1, X0 + x1, Y1 - y0, Z + DZ_RECT, color, 0, 0, 1, 1);
            return;
        }
        pose.pushPose();
        pose.translate((X0 + x0) / 16f, (Y1 - y0) / 16f, (Z + DZ_RECT) / 16f);
        pose.scale(1 / 128f, -1 / 128f, 1 / 128f);
        out.submitTextBackground(pose, 0, 0, (x1 - x0) * 8, (y1 - y0) * 8, color, Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT);
        pose.popPose();
    }

    private static void quadTextured(PoseStack pose, SubmitNodeCollector out, Identifier tex, float x0, float y0, float x1, float y1, float z, int color) {
        quadUv(pose, out, tex, x0, y0, x1, y1, z, color, 0, 0, 1, 1);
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
