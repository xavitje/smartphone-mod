package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.VideoCache;
import nl.smartphonemod.client.VideoRecorder;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

/** Plays a video: tap to pause, a progress bar, share (own videos), save as MP4 and delete. */
public class VideoPlayerApp extends PhoneApp {
    private final long video;
    private final boolean own;
    private boolean playing = true, confirmDelete;
    private long startedAt = System.currentTimeMillis();
    private float pausedAt;
    private String status;

    public VideoPlayerApp(long video, boolean own) {
        this.video = video;
        this.own = own;
    }

    @Override
    public String id() {
        return "photos";
    }

    /** Playback position in seconds (loops). */
    private float position(VideoCache.Video v) {
        if (!playing) return pausedAt;
        float len = v.seconds();
        return len <= 0 ? 0 : ((System.currentTimeMillis() - startedAt) / 1000f) % len;
    }

    @Override
    protected void build(LinearLayout col) {
        header(col, Component.translatable("smartphone.videos.video"), null);
        int vh = w / 2;
        col.addChild(new UiKit.Canvas(w, vh + 8, (g, x, y, cw, ch, hov, mx, my) -> {
            VideoCache.Video v = VideoCache.get(video);
            if (v == null) {
                UiKit.roundRect(g, x, y, cw, vh, 8, UiKit.SURFACE_2);
                UiKit.textCentered(g, Component.translatable("smartphone.photos.loading"), x + cw / 2, y + vh / 2 - 4, UiKit.TEXT_3);
                return;
            }
            float pos = position(v);
            v.show((int) (pos * v.fps));
            g.blit(RenderPipelines.GUI_TEXTURED, v.texture(), x, y, 0, 0, cw, vh, v.width, v.height, v.width, v.height);
            UiKit.cornerMask(g, x, y, cw, vh, 8, UiKit.BG);
            if (!playing || hov) {
                UiKit.circle(g, x + cw / 2, y + vh / 2, 10, 0x99000000);
                if (playing) {
                    g.fill(x + cw / 2 - 4, y + vh / 2 - 4, x + cw / 2 - 1, y + vh / 2 + 5, 0xFFFFFFFF);
                    g.fill(x + cw / 2 + 1, y + vh / 2 - 4, x + cw / 2 + 4, y + vh / 2 + 5, 0xFFFFFFFF);
                } else UiKit.playIcon(g, x + cw / 2 + 1, y + vh / 2, 10, 0xFFFFFFFF);
            }
            // progress bar and time
            float frac = v.seconds() <= 0 ? 0 : pos / v.seconds();
            g.fill(x, y + vh + 3, x + cw, y + vh + 5, UiKit.SURFACE_3);
            g.fill(x, y + vh + 3, x + (int) (cw * frac), y + vh + 5, UiKit.BLUE);
        }).onClick(this::togglePlay));
        VideoCache.Video v = VideoCache.get(video);
        if (v != null) {
            col.addChild(new UiKit.Label(Component.literal(String.format(java.util.Locale.ROOT, "0:%02d · %d fps", Math.round(v.seconds()), v.fps)),
                    UiKit.TEXT_2, w).scale(0.8f));
        }
        // Own video: share + delete on one row, save as MP4 below (full width); someone else's: only save.
        int bw = (w - 4) / 2;
        if (own) {
            LinearLayout actions = LinearLayout.horizontal().spacing(4);
            actions.addChild(new UiKit.Button(bw, 18, Component.translatable("smartphone.photos.share"), UiKit.Style.FILLED, UiKit.BLUE,
                    () -> phone.open(new ContactPickerApp(Component.translatable("smartphone.photos.share_with"), true, null, (conv, name) -> {
                        ClientPlayNetworking.send(new C2S.ShareVideo(conv, video));
                        status = Component.translatable("smartphone.photos.shared", name).getString();
                        phone.refresh();
                    }))));
            actions.addChild(new UiKit.Button(bw, 18, Component.translatable(confirmDelete ? "smartphone.photos.delete_confirm"
                    : "smartphone.photos.delete"), confirmDelete ? UiKit.Style.FILLED : UiKit.Style.TINTED, UiKit.RED, () -> {
                if (!confirmDelete) {
                    confirmDelete = true;
                    phone.refresh();
                    return;
                }
                ClientPlayNetworking.send(new C2S.VideoDelete(video));
                phone.back();
            }));
            col.addChild(actions);
        }
        col.addChild(new UiKit.Button(w, 18, Component.translatable("smartphone.videos.save"), UiKit.Style.TINTED, UiKit.GREEN, () -> {
            VideoCache.Video vv = VideoCache.get(video);
            if (vv == null) return;
            status = Component.translatable("smartphone.videos.saving").getString();
            phone.refresh();
            VideoRecorder.exportMp4(vv, path -> {
                status = path == null ? Component.translatable("smartphone.videos.save_failed").getString()
                        : Component.translatable("smartphone.videos.saved", path.getFileName().toString()).getString();
                if (phone != null) phone.refresh();
            });
        }));
        if (status != null) col.addChild(new UiKit.Label(Component.literal(status), UiKit.GREEN, w).scale(0.8f));
    }

    private void togglePlay() {
        VideoCache.Video v = VideoCache.get(video);
        if (v == null) return;
        if (playing) {
            pausedAt = position(v);
            playing = false;
        } else {
            startedAt = System.currentTimeMillis() - (long) (pausedAt * 1000);
            playing = true;
        }
        UiKit.click();
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update == PhoneScreen.Update.PHOTO) phone.refresh();
    }
}
