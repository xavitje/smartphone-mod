package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.PhotoCache;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongConsumer;

/** Photo library: a grid of your photos. In picker mode (from a chat), tapping one sends it. */
public class PhotosApp extends PhoneApp {
    private static final int COLUMNS = 3;
    private final boolean openNewest;
    private final LongConsumer picker;
    /** Picker for videos instead of photos (from a chat). */
    private boolean pickVideos;
    private boolean requested;

    public static PhotosApp pickVideo(LongConsumer picker) {
        PhotosApp app = new PhotosApp(picker);
        app.pickVideos = true;
        return app;
    }

    public PhotosApp(boolean openNewest) {
        this.openNewest = openNewest;
        this.picker = null;
    }

    public PhotosApp(LongConsumer picker) {
        this.openNewest = false;
        this.picker = picker;
    }

    @Override
    public String id() {
        return "photos";
    }

    @Override
    protected void build(LinearLayout col) {
        header(col, Component.translatable(pickVideos ? "smartphone.videos.pick" : picker != null ? "smartphone.photos.pick" : "smartphone.app.photos"),
                new UiKit.Button(40, 14, Component.translatable("smartphone.app.camera"), UiKit.Style.TINTED, UiKit.BLUE,
                        () -> phone.open(new CameraApp())));
        if (!requested) {
            requested = true;
            ClientPlayNetworking.send(new C2S.Gallery(0));
        }
        UiKit.ScrollList list = list("grid", 2, true);
        col.addChild(list);
        List<UiKit.Row> rows = new ArrayList<>();
        var videos = ClientPhoneState.videos;
        if (picker == null || pickVideos) {
            if (!videos.isEmpty()) {
                if (!pickVideos) rows.add(UiKit.headerRow(Component.translatable("smartphone.videos.title")));
                for (int i = 0; i < videos.size(); i += COLUMNS) rows.add(videoRow(videos.subList(i, Math.min(videos.size(), i + COLUMNS))));
            } else if (pickVideos) {
                rows.add(UiKit.textRow(Component.translatable("smartphone.videos.empty"), UiKit.TEXT_2));
            }
        }
        if (!pickVideos) {
            List<Long> photos = ClientPhoneState.photos;
            if (!videos.isEmpty() && picker == null && !photos.isEmpty()) rows.add(UiKit.headerRow(Component.translatable("smartphone.photos.title")));
            if (photos.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.photos.empty"), UiKit.TEXT_2));
            for (int i = 0; i < photos.size(); i += COLUMNS) {
                rows.add(gridRow(photos.subList(i, Math.min(photos.size(), i + COLUMNS))));
            }
        }
        list.rows(rows);
    }

    private UiKit.Row gridRow(List<Long> ids) {
        return new UiKit.Row() {
            private int cell(int width) {
                return (width - (COLUMNS - 1) * 2) / COLUMNS;
            }

            public int height(int width) {
                return cell(width);
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                int c = cell(width);
                for (int i = 0; i < ids.size(); i++) {
                    int px = x + i * (c + 2);
                    PhotoCache.Photo p = PhotoCache.get(ids.get(i));
                    if (p == null) {
                        g.fill(px, y, px + c, y + c, UiKit.SURFACE_2);
                    } else {
                        int side = Math.min(p.width(), p.height());
                        g.blit(RenderPipelines.GUI_TEXTURED, p.texture(), px, y, (p.width() - side) / 2f, (p.height() - side) / 2f,
                                c, c, side, side, p.width(), p.height());
                    }
                    if (hovered && mx >= px - x && mx < px - x + c) g.fill(px, y, px + c, y + c, 0x33FFFFFF);
                }
            }

            public boolean clickable() {
                return true;
            }

            public void click(int mx, int my, int width) {
                int i = mx / (cell(width) + 2);
                if (i < 0 || i >= ids.size()) return;
                long id = ids.get(i);
                if (picker != null) {
                    phone.back();
                    picker.accept(id);
                } else {
                    phone.open(new PhotoViewerApp(id, true));
                }
            }
        };
    }

    /** A row of video thumbnails, each with a play symbol and its length. */
    private UiKit.Row videoRow(List<nl.smartphonemod.network.S2C.VideoEntry> vids) {
        return new UiKit.Row() {
            private int cell(int width) {
                return (width - (COLUMNS - 1) * 2) / COLUMNS;
            }

            public int height(int width) {
                return cell(width);
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                int c = cell(width);
                for (int i = 0; i < vids.size(); i++) {
                    var v = vids.get(i);
                    int px = x + i * (c + 2);
                    var t = nl.smartphonemod.client.VideoCache.thumb(v.id());
                    if (t == null) g.fill(px, y, px + c, y + c, UiKit.SURFACE_2);
                    else {
                        int side = Math.min(t.width(), t.height());
                        g.blit(RenderPipelines.GUI_TEXTURED, t.texture(), px, y, (t.width() - side) / 2f, (t.height() - side) / 2f,
                                c, c, side, side, t.width(), t.height());
                    }
                    UiKit.circle(g, px + c / 2, y + c / 2, 7, 0x99000000);
                    UiKit.playIcon(g, px + c / 2 + 1, y + c / 2, 8, 0xFFFFFFFF);
                    String len = String.format(java.util.Locale.ROOT, "0:%02d", Math.round(v.seconds()));
                    g.text(UiKit.font(), len, px + c - UiKit.font().width(len) - 3, y + c - 10, 0xFFFFFFFF, true);
                    if (hovered && mx >= px - x && mx < px - x + c) g.fill(px, y, px + c, y + c, 0x33FFFFFF);
                }
            }

            public boolean clickable() {
                return true;
            }

            public void click(int mx, int my, int width) {
                int i = mx / (cell(width) + 2);
                if (i < 0 || i >= vids.size()) return;
                long id = vids.get(i).id();
                if (picker != null) {
                    phone.back();
                    picker.accept(id);
                } else {
                    phone.open(new VideoPlayerApp(id, true));
                }
            }
        };
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update == PhoneScreen.Update.GALLERY) {
            if (openNewest && ClientPhoneState.justRecordedVideo > 0) {
                long v = ClientPhoneState.justRecordedVideo;
                ClientPhoneState.justRecordedVideo = 0;
                phone.open(new VideoPlayerApp(v, true));
                return;
            }
            long fresh = ClientPhoneState.justTakenPhoto;
            if (openNewest && fresh > 0) {
                ClientPhoneState.justTakenPhoto = 0;
                phone.open(new PhotoViewerApp(fresh, true));
                return;
            }
            phone.refresh();
        } else if (update == PhoneScreen.Update.PHOTO) {
            phone.refresh();
        }
    }
}
