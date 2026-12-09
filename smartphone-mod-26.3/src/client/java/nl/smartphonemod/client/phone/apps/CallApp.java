package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.call.CallAvatar;
import nl.smartphonemod.client.call.CallClient;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * The call itself, on the whole screen: ringing (incoming or outgoing) and the video call. The other side fills the
 * screen (their face in front of their world, or only their world when they flip the camera), you are in the corner.
 */
public class CallApp extends PhoneApp {
    @Override
    public String id() {
        return "call";
    }

    /** Not reopened by itself: the phone opens it when a call is going on. */
    @Override
    public java.util.function.Supplier<PhoneApp> reopener() {
        return null;
    }

    @Override
    protected void build(LinearLayout col) {
        col.addChild(new View(w, h));
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update != PhoneScreen.Update.CALL) return;
        if (!CallClient.inCall()) {
            if (phone.current() == this) phone.back(); // ended: back to where you were
        }
    }

    @Override
    protected void tick() {
        if (!CallClient.inCall() && phone.current() == this) phone.back();
    }

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    private class View extends UiKit.Widget {
        private final List<Hit> hits = new ArrayList<>();

        View(int width, int height) {
            super(width, height);
            this.active = true;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            for (Hit b : hits) {
                if (event.x() >= b.x && event.x() < b.x + b.w && event.y() >= b.y && event.y() < b.y + b.h) {
                    UiKit.click();
                    b.action.run();
                    return;
                }
            }
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {}

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
            int mx = g.mouseX(), my = g.mouseY(); float a = g.partialTicks();
            hits.clear();
            int X = phone.screenX(), Y = phone.screenY(), W = phone.screenW(), H = phone.screenH();
            g.fill(X, Y, X + W, Y + H, 0xFF000000);
            if (CallClient.active() && !CallClient.showsVideo()) voiceCall(g, X, Y, W, H, mx, my);
            else if (CallClient.active()) inCall(g, X, Y, W, H, mx, my);
            else if (CallClient.incoming()) incoming(g, X, Y, W, H, mx, my);
            else outgoing(g, X, Y, W, H, mx, my);
        }

        // ------------------------------------------------------------------ the three screens

        private void inCall(GuiGraphicsExtractor g, int X, int Y, int W, int H, int mx, int my) {
            Identifier remote = CallClient.remoteTexture();
            boolean camera = CallClient.remoteCamera();
            if (camera && remote != null) {
                cover(g, remote, X, Y, W, H, CallClient.VIDEO_W, CallClient.VIDEO_H);
                if (CallClient.remoteSelfie()) CallAvatar.remote(g, X, Y + H / 6, X + W, Y + H, 1f);
            } else {
                backdrop(g, X, Y, W, H, CallClient.peerName);
                CallAvatar.remote(g, X, Y + H / 6, X + W, Y + H, 1f);
                pill(g, Component.translatable("smartphone.call.camera_off"), X + 9 + (font.width(Component.translatable("smartphone.call.camera_off")) + 12) / 2, Y + 42);
            }
            if (!CallClient.remoteLive()) pill(g, Component.translatable("smartphone.call.connecting"), X + W / 2, Y + H / 2);
            // name and time on a soft shade at the top
            shade(g, X, Y, W, 44, true);
            g.text(font, PhoneFont.bold(Component.literal(UiKit.ellipsize(CallClient.peerName, W - 70))), X + 9, Y + 18, 0xFFFFFFFF, true);
            g.text(font, CallClient.duration(), X + 9, Y + 29, 0xFFE5E5EA, true);
            if (!CallClient.voice) smallLeft(g, Component.translatable("smartphone.call.no_sound"), X + 9, Y + 56, UiKit.YELLOW);
            // you, in the corner
            int pw = Math.max(36, W * 3 / 10), ph = pw * 4 / 3, px = X + W - pw - 6, py = Y + 17;
            g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFFFFFFFF);
            Identifier local = CallClient.localTexture();
            if (local != null) {
                cover(g, local, px, py, pw, ph, CallClient.VIDEO_W, CallClient.VIDEO_H);
                if (CallClient.selfie) CallAvatar.self(g, px, py, px + pw, py + ph);
            } else {
                g.fill(px, py, px + pw, py + ph, 0xFF2C2C2E);
                CallAvatar.self(g, px, py, px + pw, py + ph);
            }
            hits.add(new Hit(px, py, pw, ph, () -> CallClient.selfie = !CallClient.selfie)); // tap yourself = flip
            // controls
            int by = Y + H - 44;
            shade(g, X, by - 10, W, 54, false);
            int gap = W / 4;
            round(g, X + gap, by + 12, 12, CallClient.cameraOn ? 0x66FFFFFF : 0xFFFFFFFF, mx, my, () -> CallClient.cameraOn = !CallClient.cameraOn);
            cameraIcon(g, X + gap, by + 12, CallClient.cameraOn ? 0xFFFFFFFF : 0xFF1C1C1E, !CallClient.cameraOn);
            round(g, X + 2 * gap, by + 12, 12, CallClient.cameraOn ? 0x66FFFFFF : 0x33FFFFFF, mx, my, () -> {
                if (CallClient.cameraOn) CallClient.selfie = !CallClient.selfie;
            });
            g.pose().pushMatrix();
            g.pose().translate(X + 2 * gap - font.width("⟲") * 0.8f, by + 6);
            g.pose().scale(1.6f, 1.6f);
            g.text(font, "⟲", 0, 0, CallClient.cameraOn ? 0xFFFFFFFF : 0x88FFFFFF, false);
            g.pose().popMatrix();
            round(g, X + 3 * gap, by + 12, 12, UiKit.RED, mx, my, CallClient::hangUp);
            CallClient.drawHandset(g, X + 3 * gap, by + 12, 0xFFFFFFFF, true);
            small(g, Component.translatable("smartphone.call.camera"), X + gap, by + 27);
            small(g, Component.translatable("smartphone.call.flip"), X + 2 * gap, by + 27);
            small(g, Component.translatable("smartphone.call.end"), X + 3 * gap, by + 27);
        }

        private void incoming(GuiGraphicsExtractor g, int X, int Y, int W, int H, int mx, int my) {
            backdrop(g, X, Y, W, H, CallClient.peerName);
            if (CallClient.video) CallAvatar.remote(g, X, Y + H / 5, X + W, Y + H * 4 / 5, 1.3f);
            else face(g, X + W / 2, Y + H * 2 / 5, W * 2 / 5);
            title(g, X, Y, W, Component.translatable(CallClient.video ? "smartphone.call.incoming" : "smartphone.call.incoming_voice"));
            int by = Y + H - 46, left = X + W / 4, right = X + W * 3 / 4;
            int pulse = (int) (Math.abs(Math.sin(System.currentTimeMillis() / 250.0)) * 2);
            round(g, left, by + 12, 14, UiKit.RED, mx, my, CallClient::decline);
            CallClient.drawHandset(g, left, by + 12, 0xFFFFFFFF, true);
            round(g, right, by + 12, 14 + pulse, UiKit.GREEN, mx, my, CallClient::accept);
            CallClient.drawHandset(g, right, by + 12, 0xFFFFFFFF, false);
            small(g, Component.translatable("smartphone.call.decline"), left, by + 30);
            small(g, Component.translatable("smartphone.call.accept"), right, by + 30);
        }

        private void outgoing(GuiGraphicsExtractor g, int X, int Y, int W, int H, int mx, int my) {
            // like a phone: your own camera while it rings
            Identifier local = CallClient.localTexture();
            if (local != null) {
                cover(g, local, X, Y, W, H, CallClient.VIDEO_W, CallClient.VIDEO_H);
                if (CallClient.selfie) CallAvatar.self(g, X, Y + H / 6, X + W, Y + H);
                g.fill(X, Y, X + W, Y + H, 0x55000000);
            } else {
                backdrop(g, X, Y, W, H, CallClient.peerName);
                face(g, X + W / 2, Y + H * 2 / 5, W * 2 / 5);
            }
            int dots = (int) (System.currentTimeMillis() / 400 % 4);
            title(g, X, Y, W, Component.translatable("smartphone.call.calling").append(".".repeat(dots)));
            int by = Y + H - 46;
            round(g, X + W / 2, by + 12, 14, UiKit.RED, mx, my, CallClient::hangUp);
            CallClient.drawHandset(g, X + W / 2, by + 12, 0xFFFFFFFF, true);
            small(g, Component.translatable("smartphone.call.end"), X + W / 2, by + 30);
        }

        /** A normal call (no camera on either side): their face, name, time and whether there is sound. */
        private void voiceCall(GuiGraphicsExtractor g, int X, int Y, int W, int H, int mx, int my) {
            backdrop(g, X, Y, W, H, CallClient.peerName);
            int size = W * 2 / 5, cy = Y + H * 2 / 5;
            // a soft ring that pulses while you are connected
            int pulse = (int) (Math.abs(Math.sin(System.currentTimeMillis() / 600.0)) * 4);
            UiKit.circle(g, X + W / 2, cy, size * 3 / 4 + pulse, 0x22FFFFFF);
            face(g, X + W / 2, cy, size);
            title(g, X, Y, W, Component.literal(CallClient.duration()));
            Component sound = Component.translatable(CallClient.voice ? "smartphone.call.sound_on" : "smartphone.call.no_sound");
            int sw = font.width(sound) + 12, sy = cy + size * 3 / 4 + 10;
            UiKit.roundRect(g, X + (W - sw) / 2, sy - 2, sw, 12, 6, CallClient.voice ? 0x6630D158 : 0x66FF9F0A);
            g.text(font, sound, X + (W - sw) / 2 + 6, sy, 0xFFFFFFFF, false);
            if (!CallClient.voice) {
                Component hint = Component.translatable("smartphone.call.no_sound_hint");
                var lines = font.split(hint, (int) ((W - 16) / 0.8f));
                int ly = sy + 14;
                for (var line : lines) {
                    g.pose().pushMatrix();
                    g.pose().translate(X + (W - font.width(line) * 0.8f) / 2f, ly);
                    g.pose().scale(0.8f, 0.8f);
                    g.text(font, line, 0, 0, 0xFFD1D1D6, false);
                    g.pose().popMatrix();
                    ly += 8;
                }
            }
            int by = Y + H - 44, gap = W / 3;
            round(g, X + gap, by + 12, 12, 0x66FFFFFF, mx, my, () -> {
                CallClient.cameraOn = true;
                CallClient.selfie = true;
            });
            cameraIcon(g, X + gap, by + 12, 0xFFFFFFFF, false);
            round(g, X + 2 * gap, by + 12, 12, UiKit.RED, mx, my, CallClient::hangUp);
            CallClient.drawHandset(g, X + 2 * gap, by + 12, 0xFFFFFFFF, true);
            small(g, Component.translatable("smartphone.call.video"), X + gap, by + 27);
            small(g, Component.translatable("smartphone.call.end"), X + 2 * gap, by + 27);
        }

        /** Their face from their skin (with the hat layer), as a big square with soft corners. */
        private void face(GuiGraphicsExtractor g, int cx, int cy, int size) {
            Identifier skin = CallClient.peerSkin();
            int x = cx - size / 2, y = cy - size / 2;
            if (skin == null) {
                UiKit.avatar(g, x, y, size, CallClient.peerName, false);
                return;
            }
            UiKit.roundRect(g, x - 2, y - 2, size + 4, size + 4, 5, 0x55FFFFFF);
            g.blit(GuiPipeline.TEXTURED, skin, x, y, 8, 8, size, size, 8, 8, 64, 64);
            int o = size / 16;
            g.blit(GuiPipeline.TEXTURED, skin, x - o, y - o, 40, 8, size + 2 * o, size + 2 * o, 8, 8, 64, 64);
        }

        private void smallLeft(GuiGraphicsExtractor g, Component text, int x, int y, int color) {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(0.8f, 0.8f);
            g.text(font, text, 0, 0, color, true);
            g.pose().popMatrix();
        }

        // ------------------------------------------------------------------ drawing helpers

        private void title(GuiGraphicsExtractor g, int X, int Y, int W, Component sub) {
            Component name = PhoneFont.bold(Component.literal(UiKit.ellipsize(CallClient.peerName, (int) ((W - 16) / 1.6f))));
            float s = 1.6f;
            int nw = (int) (font.width(name) * s);
            g.pose().pushMatrix();
            g.pose().translate(X + (W - nw) / 2f, Y + 24);
            g.pose().scale(s, s);
            g.text(font, name, 0, 0, 0xFFFFFFFF, true);
            g.pose().popMatrix();
            g.text(font, sub, X + (W - font.width(sub)) / 2, Y + 41, 0xFFE5E5EA, true);
        }

        private void backdrop(GuiGraphicsExtractor g, int X, int Y, int W, int H, String name) {
            int c = UiKit.avatarColor(name);
            g.fillGradient(X, Y, X + W, Y + H, UiKit.shade(c, 0.55f), 0xFF0B0B0D);
        }

        private void shade(GuiGraphicsExtractor g, int X, int y, int W, int h, boolean top) {
            g.fillGradient(X, y, X + W, y + h, top ? 0x99000000 : 0x00000000, top ? 0x00000000 : 0x99000000);
        }

        private void cover(GuiGraphicsExtractor g, Identifier tex, int x, int y, int bw, int bh, int tw, int th) {
            float scale = Math.max(bw / (float) tw, bh / (float) th);
            int sw = Math.max(1, Math.round(bw / scale)), sh = Math.max(1, Math.round(bh / scale));
            g.blit(GuiPipeline.TEXTURED, tex, x, y, (tw - sw) / 2f, (th - sh) / 2f, bw, bh, sw, sh, tw, th);
        }

        private void round(GuiGraphicsExtractor g, int cx, int cy, int r, int color, int mx, int my, Runnable action) {
            boolean over = (mx - cx) * (mx - cx) + (my - cy) * (my - cy) <= r * r;
            UiKit.circle(g, cx, cy, r, over ? UiKit.shade(color, 1.15f) : color);
            hits.add(new Hit(cx - r, cy - r, 2 * r, 2 * r, action));
        }

        private void small(GuiGraphicsExtractor g, Component text, int cx, int y) {
            g.pose().pushMatrix();
            g.pose().translate(cx - font.width(text) * 0.4f, y);
            g.pose().scale(0.8f, 0.8f);
            g.text(font, text, 0, 0, 0xFFFFFFFF, true);
            g.pose().popMatrix();
        }

        private void pill(GuiGraphicsExtractor g, Component text, int cx, int y) {
            int tw = font.width(text) + 12;
            UiKit.roundRect(g, cx - tw / 2, y - 2, tw, 12, 6, 0xAA000000);
            g.text(font, text, cx - tw / 2 + 6, y, 0xFFFFFFFF, false);
        }

        private void cameraIcon(GuiGraphicsExtractor g, int cx, int cy, int color, boolean crossed) {
            UiKit.roundRect(g, cx - 6, cy - 3, 8, 7, 2, color);
            g.fill(cx + 2, cy - 1, cx + 3, cy + 2, color);
            g.fill(cx + 3, cy - 2, cx + 4, cy + 3, color);
            g.fill(cx + 4, cy - 3, cx + 6, cy + 4, color);
            if (crossed) for (int i = -6; i <= 6; i++) g.fill(cx + i, cy + i * 5 / 6, cx + i + 1, cy + i * 5 / 6 + 2, UiKit.RED);
        }
    }
}
