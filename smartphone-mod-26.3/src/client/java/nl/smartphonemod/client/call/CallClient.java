package nl.smartphonemod.client.call;

import com.mojang.blaze3d.platform.NativeImage;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.client.ClientConfig;
import nl.smartphonemod.client.PhoneKeys;
import nl.smartphonemod.client.hud.Notifications;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import nl.smartphonemod.registry.ModSounds;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import nl.smartphonemod.client.FrameGrabber;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import nl.smartphonemod.client.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Your side of a video call: the state the server tells us, the ringtone, the HUD hint while the phone is away,
 * and the video. While a call is on, a small portrait crop of what you see is sent about 8 times a second as a JPEG
 * (only the world, grabbed before the HUD and the phone are drawn), together with where you look, so the other side
 * can show your face (your skin, moving your head) in front of your world.
 */
public final class CallClient {
    private CallClient() {}

    public static final int VIDEO_W = 144, VIDEO_H = 192, FPS = 8;
    private static final Identifier REMOTE = SmartphoneMod.id("dynamic/call_remote");
    private static final Identifier LOCAL = SmartphoneMod.id("dynamic/call_local");
    /** Twice the video size (then averaged down on the worker), from the GPU's own downscaling. */
    private static final FrameGrabber GRABBER = new FrameGrabber("Call video", VIDEO_H * 2);
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Smartphone-Call");
        t.setDaemon(true);
        return t;
    });

    // ------------------------------------------------------------------ state

    public static long id;
    public static UUID peer;
    public static String peerName = "";
    public static int state = S2C.CALL_ENDED;
    public static long stateSince, activeSince;
    /** Your own camera: on/off and front (your face in front of your world) or back (only your world). */
    public static boolean cameraOn = true, selfie = true;
    /** A video call (or a normal one), and whether you hear each other (Simple Voice Chat on both sides). */
    public static boolean video = true, voice;
    public static List<S2C.CallEntry> log = List.of();

    // the other side
    public static float remoteYaw, remotePitch;
    public static int remoteFlags;
    public static long remoteAt;
    private static DynamicTexture remoteTex, localTex;
    private static boolean remoteImage, localImage;

    public static boolean inCall() {
        return state != S2C.CALL_ENDED;
    }

    public static boolean active() {
        return state == S2C.CALL_ACTIVE;
    }

    public static boolean incoming() {
        return state == S2C.CALL_INCOMING;
    }

    /** "1:23" since the call was answered. */
    public static String duration() {
        if (!active()) return "…";
        long s = (System.currentTimeMillis() - activeSince) / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    public static boolean remoteCamera() {
        return (remoteFlags & C2S.CallFlags.CAMERA) != 0 && remoteImage;
    }

    public static boolean remoteSelfie() {
        return (remoteFlags & C2S.CallFlags.SELFIE) != 0;
    }

    /** Whether the other side still sends anything (a frozen picture otherwise shows "connecting"). */
    public static boolean remoteLive() {
        return System.currentTimeMillis() - remoteAt < 2500;
    }

    public static Identifier remoteTexture() {
        return remoteImage ? REMOTE : null;
    }

    public static Identifier localTexture() {
        return localImage && cameraOn ? LOCAL : null;
    }

    // ------------------------------------------------------------------ actions

    public static void call(UUID who, String name, boolean withVideo) {
        if (inCall()) return;
        peer = who;
        peerName = name;
        ClientPlayNetworking.send(new C2S.CallStart(who, withVideo));
    }

    /** The other player's skin (for their face), or null when the game doesn't know it. */
    public static Identifier peerSkin() {
        Minecraft mc = Minecraft.getInstance();
        if (peer == null || mc.getConnection() == null) return null;
        var info = mc.getConnection().getPlayerInfo(peer);
        return info == null ? null : info.getSkin().body().texturePath();
    }

    /** Whether the call shows video right now (your camera or theirs is on); otherwise it looks like a normal call. */
    public static boolean showsVideo() {
        return cameraOn || remoteCamera();
    }

    public static void accept() {
        if (incoming()) ClientPlayNetworking.send(new C2S.CallAnswer(id, true));
    }

    public static void decline() {
        if (incoming()) ClientPlayNetworking.send(new C2S.CallAnswer(id, false));
    }

    public static void hangUp() {
        if (inCall()) ClientPlayNetworking.send(new C2S.CallEnd(id));
    }

    // ------------------------------------------------------------------ from the server

    public static void onUpdate(S2C.CallUpdate p) {
        Minecraft mc = Minecraft.getInstance();
        int old = state;
        if (p.state() == S2C.CALL_ENDED) {
            if (inCall() && p.id() != id && p.id() != 0) return; // about an older call
            String name = p.peerName().isEmpty() ? peerName : p.peerName();
            reset();
            if (old == S2C.CALL_ACTIVE || old == S2C.CALL_OUTGOING) play(ModSounds.CALL_END, 0.7f);
            if (!p.reason().isEmpty()) {
                boolean missed = p.reason().equals("smartphone.call.end.missed");
                Notifications.post("calls", missed ? Component.translatable("smartphone.call.missed_title") : Component.literal(name),
                        missed ? Component.literal(name) : Component.translatable(p.reason()), false,
                        nl.smartphonemod.client.phone.apps.CallsApp::new);
            }
            ClientPlayNetworking.send(C2S.CallLogRequest.INSTANCE);
        } else {
            id = p.id();
            peer = p.peer();
            peerName = p.peerName();
            state = p.state();
            video = p.video();
            voice = p.voice();
            stateSince = System.currentTimeMillis();
            if (state == S2C.CALL_ACTIVE) {
                activeSince = stateSince;
                remoteAt = stateSince;
                play(ModSounds.CALL_CONNECT, 0.7f);
            }
            if (old == S2C.CALL_ENDED) {
                cameraOn = p.video();
                selfie = true;
            }
            if (state == S2C.CALL_INCOMING && PhoneScreen.visible() instanceof PhoneScreen phone && mc.gui.screen() == phone) phone.showCall();
        }
        updateRing();
        if (PhoneScreen.visible() instanceof PhoneScreen phone) phone.onUpdate(PhoneScreen.Update.CALL);
    }

    public static void onFrame(S2C.CallFrame f) {
        if (f.id() != id || !active()) return;
        remoteYaw = f.yaw();
        remotePitch = f.pitch();
        remoteFlags = f.flags();
        remoteAt = System.currentTimeMillis();
        if (f.jpeg().length == 0) return;
        long call = id;
        byte[] jpeg = f.jpeg();
        WORKER.execute(() -> {
            NativeImage img = decode(jpeg);
            if (img == null) return;
            Minecraft.getInstance().execute(() -> {
                if (call != id || !active()) {
                    img.close();
                    return;
                }
                remoteTex = upload(remoteTex, REMOTE, img, "Call video");
                remoteImage = true;
            });
        });
    }

    public static void onLog(S2C.CallLog l) {
        log = l.calls();
        if (PhoneScreen.visible() instanceof PhoneScreen phone) phone.onUpdate(PhoneScreen.Update.CALL);
    }

    public static void reset() {
        state = S2C.CALL_ENDED;
        id = 0;
        remoteImage = false;
        localImage = false;
        remoteFlags = 0;
        voice = false;
        stopRing();
    }

    // ------------------------------------------------------------------ video

    private static long nextFrameAt;
    private static int poseTicks;

    public static void init() {
        LevelRenderEvents.END_MAIN.register(ctx -> capture());
    }

    private static int flags(Minecraft mc) {
        int f = 0;
        if (cameraOn) f |= C2S.CallFlags.CAMERA;
        if (selfie) f |= C2S.CallFlags.SELFIE;
        if (mc.player != null) {
            if (mc.player.isShiftKeyDown()) f |= C2S.CallFlags.SNEAKING;
            if (mc.player.getDeltaMovement().horizontalDistanceSqr() > 0.002) f |= C2S.CallFlags.MOVING;
            if (mc.player.getSwingAnimation(0) > 0) f |= C2S.CallFlags.SWINGING;
        }
        return f;
    }

    /** Grabs the world (right after it is drawn, before HUD and screens) a few times a second while in a call. */
    private static void capture() {
        if (!inCall() || !cameraOn) return;
        long now = System.currentTimeMillis();
        if (now < nextFrameAt) return;
        nextFrameAt = Math.max(nextFrameAt + 1000 / FPS, now - 50);
        Minecraft mc = Minecraft.getInstance();
        long call = id;
        GRABBER.grab(mc.gameRenderer.mainRenderTarget(), frame -> WORKER.execute(() -> {
            byte[] jpeg;
            BufferedImage small;
            try {
                int[] px = FrameGrabber.cropScale(frame, frame.height() * VIDEO_W / VIDEO_H, frame.height(), VIDEO_W, VIDEO_H);
                small = new BufferedImage(VIDEO_W, VIDEO_H, BufferedImage.TYPE_INT_RGB);
                small.setRGB(0, 0, VIDEO_W, VIDEO_H, px, 0, VIDEO_W);
                jpeg = jpeg(small, 0.6f);
            } catch (Exception e) {
                SmartphoneMod.LOGGER.warn("Call frame failed", e);
                return;
            }
            NativeImage preview = toNative(small);
            mc.execute(() -> {
                if (call != id || !inCall()) {
                    preview.close();
                    return;
                }
                localTex = upload(localTex, LOCAL, preview, "Call preview");
                localImage = true;
                if (active() && cameraOn && ClientPlayNetworking.canSend(C2S.CallFrame.ID)) {
                    ClientPlayNetworking.send(new C2S.CallFrame(id, jpeg, yaw(mc), pitch(mc), flags(mc)));
                    poseTicks = 0;
                }
            });
        }));
    }

    private static float yaw(Minecraft mc) {
        return mc.player == null ? 0 : mc.player.getYHeadRot();
    }

    private static float pitch(Minecraft mc) {
        return mc.player == null ? 0 : mc.player.getXRot();
    }

    private static byte[] jpeg(BufferedImage img, float quality) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(img, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static NativeImage decode(byte[] jpeg) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
            if (img == null || img.getWidth() > 512 || img.getHeight() > 512) return null;
            return toNative(img);
        } catch (Exception e) {
            return null;
        }
    }

    private static NativeImage toNative(BufferedImage img) {
        NativeImage ni = new NativeImage(img.getWidth(), img.getHeight(), false);
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++) ni.setPixel(x, y, 0xFF000000 | img.getRGB(x, y));
        return ni;
    }

    /** Copies {@code img} into the texture (made or remade when the size changes). Closes {@code img}. */
    private static DynamicTexture upload(DynamicTexture tex, Identifier id, NativeImage img, String label) {
        Minecraft mc = Minecraft.getInstance();
        if (tex == null || tex.getPixels() == null || tex.getPixels().getWidth() != img.getWidth() || tex.getPixels().getHeight() != img.getHeight()) {
            tex = new DynamicTexture(() -> label, img);
            tex.register(id);
            return tex;
        }
        tex.getPixels().copyFrom(img);
        img.close();
        tex.upload();
        return tex;
    }

    // ------------------------------------------------------------------ every tick

    public static void tick(Minecraft mc) {
        if (!active() || mc.player == null) return;
        // With the camera off, still tell the other side where you look (a few times a second).
        if (!cameraOn && ++poseTicks >= 3 && ClientPlayNetworking.canSend(C2S.CallFrame.ID)) {
            poseTicks = 0;
            ClientPlayNetworking.send(new C2S.CallFrame(id, new byte[0], yaw(mc), pitch(mc), flags(mc)));
        }
    }

    // ------------------------------------------------------------------ sound

    private static SoundInstance ring;

    private static void updateRing() {
        SoundEvent want = state == S2C.CALL_INCOMING ? (ClientConfig.get().doNotDisturb ? ModSounds.VIBRATE : ModSounds.CALL_RING)
                : state == S2C.CALL_OUTGOING ? ModSounds.CALL_RINGBACK : null;
        if (ring != null && want != null && ring.getIdentifier().equals(want.location())) return;
        stopRing();
        if (want == null) return;
        ring = new SimpleSoundInstance(want.location(), SoundSource.UI, want == ModSounds.CALL_RINGBACK ? 0.5f : 0.9f, 1f,
                SoundInstance.createUnseededRandom(), true, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        Minecraft.getInstance().getSoundManager().play(ring);
    }

    private static void stopRing() {
        if (ring != null) Minecraft.getInstance().getSoundManager().stop(ring);
        ring = null;
    }

    private static void play(SoundEvent sound, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), 1f, volume));
    }

    // ------------------------------------------------------------------ HUD (phone put away)

    public static final Identifier HUD_ID = SmartphoneMod.id("call");

    public static void render(GuiGraphicsExtractor g) {
        DeltaTracker delta = g.deltaTracker();
        Minecraft mc = Minecraft.getInstance();
        if (!inCall() || mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() instanceof PhoneScreen) return;
        nl.smartphonemod.client.ui.PhoneFont.push();
        try {
            var font = mc.font;
            if (incoming()) {
                Component title = Component.translatable(video ? "smartphone.call.incoming_hud_video" : "smartphone.call.incoming_hud", peerName);
                Component hint = Component.translatable("smartphone.call.answer_hint", PhoneKeys.OPEN.getTranslatedKeyMessage());
                int w = Math.max(font.width(title), font.width(hint)) + 40, h = 30, x = (g.guiWidth() - w) / 2, y = 8;
                UiKit.roundRect(g, x, y, w, h, 12, UiKit.withAlpha(0xFF1C1C1E, 0xEE));
                int pulse = (int) (Math.abs(Math.sin(System.currentTimeMillis() / 220.0)) * 3);
                UiKit.circle(g, x + 15, y + 15, 8 + pulse / 2, UiKit.GREEN);
                drawHandset(g, x + 15, y + 15, 0xFFFFFFFF, false);
                g.text(font, title, x + 30, y + 6, 0xFFFFFFFF, false);
                g.text(font, hint, x + 30, y + 17, 0xFFAEAEB2, false);
            } else {
                String text = active() ? peerName + "  " + duration() : Component.translatable("smartphone.call.calling_hud", peerName).getString();
                int w = font.width(text) + 22, x = 6, y = g.guiHeight() / 2 - 60;
                UiKit.roundRect(g, x, y, w, 14, 7, UiKit.withAlpha(UiKit.GREEN, 0xE6));
                UiKit.circle(g, x + 8, y + 7, 2, 0xFFFFFFFF);
                g.text(font, text, x + 14, y + 3, 0xFFFFFFFF, false);
            }
        } finally {
            nl.smartphonemod.client.ui.PhoneFont.pop();
        }
    }

    /** A tiny telephone handset (for buttons and the HUD); {@code down} = hang up (turned sideways). */
    public static void drawHandset(GuiGraphicsExtractor g, int cx, int cy, int color, boolean down) {
        if (down) {
            g.fill(cx - 5, cy - 1, cx + 5, cy + 1, color);
            g.fill(cx - 6, cy - 1, cx - 3, cy + 3, color);
            g.fill(cx + 3, cy - 1, cx + 6, cy + 3, color);
        } else {
            g.fill(cx - 4, cy - 4, cx - 1, cy - 1, color);
            g.fill(cx - 4, cy - 2, cx - 2, cy + 3, color);
            g.fill(cx - 3, cy + 2, cx + 2, cy + 4, color);
            g.fill(cx + 1, cy + 1, cx + 4, cy + 4, color);
        }
    }
}
