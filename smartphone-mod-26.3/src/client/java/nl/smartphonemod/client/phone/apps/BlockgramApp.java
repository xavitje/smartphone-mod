package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.PhotoCache;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Blockgram: a feed of photos that players post from their gallery, with likes, comments and follows.
 * One class shows the feed (everyone / following) and a player's profile; {@link Comments} and {@link NewPost}
 * are the other two screens.
 */
public class BlockgramApp extends PhoneApp {
    /** What the server sent last, per list ("mode:profile"). */
    private record Page(List<S2C.GramEntry> posts, boolean more, Optional<S2C.GramProfile> info) {}

    private static final Map<String, Page> PAGES = new HashMap<>();
    private static final Map<Long, S2C.GramComments> COMMENTS = new HashMap<>();

    public static void receive(S2C.GramFeed f) {
        String key = f.mode() + ":" + f.profile();
        Page old = PAGES.get(key);
        List<S2C.GramEntry> posts = new ArrayList<>(f.append() && old != null ? old.posts() : List.of());
        posts.addAll(f.posts());
        PAGES.put(key, new Page(posts, f.more(), f.info().isPresent() ? f.info() : old == null ? Optional.empty() : old.info()));
    }

    public static void receive(S2C.GramComments c) {
        COMMENTS.put(c.id(), c);
        // fresh counts (or a deleted post) for every list it is in
        PAGES.replaceAll((k, page) -> {
            List<S2C.GramEntry> posts = new ArrayList<>();
            for (S2C.GramEntry e : page.posts()) {
                if (e.id() != c.id()) posts.add(e);
                else c.post().ifPresent(posts::add);
            }
            return new Page(posts, page.more(), page.info());
        });
    }

    public static void reset() {
        PAGES.clear();
        COMMENTS.clear();
    }

    /** Changes a post in every list (a like, a deletion) before the server answers. */
    private static void patch(long id, java.util.function.UnaryOperator<S2C.GramEntry> change) {
        PAGES.replaceAll((k, page) -> {
            List<S2C.GramEntry> posts = new ArrayList<>();
            for (S2C.GramEntry e : page.posts()) {
                S2C.GramEntry n = e.id() == id ? change.apply(e) : e;
                if (n != null) posts.add(n);
            }
            return new Page(posts, page.more(), page.info());
        });
    }

    private final String profile; // null = the feed
    private int mode; // 0 everyone, 1 following
    private boolean requested;
    private long confirmDelete;

    public BlockgramApp() {
        this.profile = null;
    }

    /** A player's profile: their posts, followers, and a follow button. */
    public BlockgramApp(String profile) {
        this.profile = profile;
    }

    @Override
    public String id() {
        return "blockgram";
    }

    private int listMode() {
        return profile == null ? mode : 2;
    }

    private String key() {
        return listMode() + ":" + (profile == null ? "" : profile);
    }

    private void load(long before) {
        ClientPlayNetworking.send(new C2S.GramFeed(listMode(), profile == null ? "" : profile, before));
    }

    @Override
    protected void build(LinearLayout col) {
        String me = mc.player == null ? "" : mc.player.getName().getString();
        UiKit.Button trailing = profile == null
                ? new UiKit.Button(40, 14, Component.translatable("smartphone.gram.new"), UiKit.Style.TINTED, UiKit.PINK,
                        () -> phone.open(new PhotosApp(photo -> phone.open(new NewPost(photo)))))
                : null;
        header(col, profile == null ? Component.translatable("smartphone.app.blockgram") : Component.literal(profile), trailing);
        if (!requested) {
            requested = true;
            load(0);
        }
        Page page = PAGES.get(key());
        if (profile == null) {
            col.addChild(new UiKit.Segmented(w, List.of(Component.translatable("smartphone.gram.tab.all"),
                    Component.translatable("smartphone.gram.tab.following"), Component.translatable("smartphone.gram.tab.me")), mode, i -> {
                if (i == 2) {
                    phone.open(new BlockgramApp(me));
                    return;
                }
                mode = i;
                requested = false;
                phone.refresh();
            }));
        } else if (page != null && page.info().isPresent()) {
            profileHeader(col, page.info().get());
        }
        UiKit.ScrollList list = list("posts" + mode, 6, true);
        col.addChild(list);
        List<UiKit.Row> rows = new ArrayList<>();
        if (page == null) {
            rows.add(UiKit.textRow(Component.translatable("smartphone.loading"), UiKit.TEXT_3));
        } else {
            if (page.posts().isEmpty()) {
                rows.add(UiKit.textRow(Component.translatable(profile != null ? "smartphone.gram.empty_profile"
                        : mode == 1 ? "smartphone.gram.empty_following" : "smartphone.gram.empty"), UiKit.TEXT_2));
            }
            for (S2C.GramEntry e : page.posts()) rows.add(new PostRow(e));
            if (page.more()) {
                long last = page.posts().get(page.posts().size() - 1).id();
                rows.add(new UiKit.ListRow(null, Component.translatable("smartphone.gram.more"), null, null, 0, () -> load(last)));
            }
        }
        list.rows(rows);
    }

    private void profileHeader(LinearLayout col, S2C.GramProfile p) {
        col.addChild(new UiKit.Canvas(w, 30, (g, x, y, cw, ch, hov, mx, my) -> {
            UiKit.avatar(g, x, y + 3, 22, p.name(), false);
            int cx = x + 28, step = (cw - 28) / 3;
            stat(g, cx, y + 4, p.posts(), "smartphone.gram.posts");
            stat(g, cx + step, y + 4, p.followers(), "smartphone.gram.followers");
            stat(g, cx + 2 * step, y + 4, p.following(), "smartphone.gram.following");
        }));
        if (!p.me()) {
            col.addChild(new UiKit.Button(w, 16, Component.translatable(p.followed() ? "smartphone.gram.unfollow" : "smartphone.gram.follow"),
                    p.followed() ? UiKit.Style.GREY : UiKit.Style.FILLED, UiKit.BLUE, () -> {
                        UiKit.click();
                        ClientPlayNetworking.send(new C2S.GramFollow(p.name(), !p.followed()));
                    }));
        }
    }

    private void stat(GuiGraphicsExtractor g, int x, int y, int n, String key) {
        g.text(font, PhoneFont.bold(Component.literal(Integer.toString(n))), x, y, UiKit.TEXT, false);
        g.pose().pushMatrix();
        g.pose().translate(x, y + 11);
        g.pose().scale(0.7f, 0.7f);
        g.text(font, Component.translatable(key), 0, 0, UiKit.TEXT_2, false);
        g.pose().popMatrix();
    }

    static void heart(GuiGraphicsExtractor g, int x, int y, boolean filled, int color) {
        // 9x8 pixel heart
        String[] rows = {".XX...XX.", "XXXX.XXXX", "XXXXXXXXX", "XXXXXXXXX", ".XXXXXXX.", "..XXXXX..", "...XXX...", "....X...."};
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < 9; c++) {
                if (rows[r].charAt(c) != 'X') continue;
                boolean edge = r == 0 || c == 0 || c == 8 || rows[r - 1].charAt(c) != 'X' || rows[r].charAt(c - 1) != 'X'
                        || rows[r].charAt(c + 1) != 'X' || r + 1 >= rows.length || rows[r + 1].charAt(c) != 'X';
                if (filled || edge) g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
            }
        }
    }

    static void bubble(GuiGraphicsExtractor g, int x, int y, int color) {
        UiKit.roundRect(g, x, y, 10, 7, 3, color);
        UiKit.roundRect(g, x + 1, y + 1, 8, 5, 2, UiKit.BG);
        g.fill(x + 2, y + 7, x + 4, y + 9, color);
    }

    /** One post: name and time, the photo (square), likes and comments, caption. */
    private class PostRow implements UiKit.Row {
        private final S2C.GramEntry e;

        PostRow(S2C.GramEntry e) {
            this.e = e;
        }

        private List<FormattedCharSequence> caption(int width) {
            return e.caption().isEmpty() ? List.of() : font.split(Component.literal(e.caption()), width - 4);
        }

        @Override
        public int height(int width) {
            List<FormattedCharSequence> c = caption(width);
            return 16 + width + 15 + c.size() * 10 + 2;
        }

        @Override
        public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
            UiKit.avatar(g, x, y + 1, 12, e.owner(), false);
            g.text(font, PhoneFont.bold(Component.literal(e.owner())), x + 16, y + 3, UiKit.TEXT, false);
            UiKit.textRight(g, NotificationsApp.ago(e.time()), x + width - 2, y + 3, UiKit.TEXT_3);
            int iy = y + 16;
            PhotoCache.Photo p = PhotoCache.get(e.photo());
            if (p == null) {
                g.fill(x, iy, x + width, iy + width, UiKit.SURFACE_2);
                UiKit.textCentered(g, Component.translatable("smartphone.photos.loading"), x + width / 2, iy + width / 2 - 4, UiKit.TEXT_3);
            } else {
                int side = Math.min(p.width(), p.height());
                g.blit(RenderPipelines.GUI_TEXTURED, p.texture(), x, iy, (p.width() - side) / 2f, (p.height() - side) / 2f,
                        width, width, side, side, p.width(), p.height());
            }
            int ay = iy + width + 4;
            heart(g, x + 2, ay, e.liked(), e.liked() ? UiKit.RED : UiKit.TEXT);
            g.text(font, Integer.toString(e.likes()), x + 14, ay, UiKit.TEXT, false);
            bubble(g, x + 34, ay, UiKit.TEXT);
            g.text(font, Integer.toString(e.comments()), x + 47, ay, UiKit.TEXT, false);
            if (e.canDelete()) {
                Component del = Component.translatable(confirmDelete == e.id() ? "smartphone.gram.delete_confirm" : "smartphone.gram.delete");
                UiKit.textRight(g, del, x + width - 2, ay, UiKit.RED);
            }
            int cy = ay + 13;
            for (FormattedCharSequence line : caption(width)) {
                g.text(font, line, x + 2, cy, UiKit.TEXT_2, false);
                cy += 10;
            }
        }

        @Override
        public boolean clickable() {
            return true;
        }

        @Override
        public void click(int mx, int my, int width) {
            int ay = 16 + width + 4;
            if (my < 16) {
                if (profile == null || !profile.equals(e.owner())) phone.open(new BlockgramApp(e.owner()));
            } else if (my < 16 + width) {
                if (!e.liked()) like(); // tap the photo to like it
            } else if (my < ay + 12) {
                if (mx < 30) like();
                else if (mx < 62) phone.open(new Comments(e));
                else if (e.canDelete() && mx > width - 50) {
                    if (confirmDelete != e.id()) confirmDelete = e.id();
                    else {
                        ClientPlayNetworking.send(new C2S.GramDelete(e.id(), 0));
                        patch(e.id(), x -> null);
                        confirmDelete = 0;
                    }
                    phone.refresh();
                }
            } else {
                phone.open(new Comments(e));
            }
        }

        private void like() {
            UiKit.click();
            boolean now = !e.liked();
            ClientPlayNetworking.send(new C2S.GramLike(e.id(), now));
            patch(e.id(), x -> x.withLike(now));
            phone.refresh();
        }
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update == PhoneScreen.Update.GRAM || update == PhoneScreen.Update.PHOTO) phone.refresh();
    }

    // ------------------------------------------------------------------ comments

    /** The comments under a post, newest at the bottom, with a box to add one. */
    public static class Comments extends PhoneApp {
        private final S2C.GramEntry post;
        private boolean requested, scrollDown = true;

        public Comments(S2C.GramEntry post) {
            this.post = post;
        }

        @Override
        public String id() {
            return "blockgram";
        }

        @Override
        public java.util.function.Supplier<PhoneApp> reopener() {
            return null;
        }

        @Override
        protected void build(LinearLayout col) {
            header(col, Component.translatable("smartphone.gram.comments"), null);
            if (!requested) {
                requested = true;
                ClientPlayNetworking.send(new C2S.GramComment(post.id(), ""));
            }
            S2C.GramComments c = COMMENTS.get(post.id());
            UiKit.ScrollList list = list("comments", 4, true);
            col.addChild(list);
            List<UiKit.Row> rows = new ArrayList<>();
            if (!post.caption().isEmpty()) {
                rows.add(UiKit.textRow(Component.empty().append(PhoneFont.bold(Component.literal(post.owner())))
                        .append(" " + post.caption()), UiKit.TEXT));
            }
            if (c == null) rows.add(UiKit.textRow(Component.translatable("smartphone.loading"), UiKit.TEXT_3));
            else if (c.post().isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.gram.gone"), UiKit.TEXT_2));
            else if (c.comments().isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.gram.no_comments"), UiKit.TEXT_3));
            else for (S2C.GramCommentEntry k : c.comments()) rows.add(commentRow(k));
            list.rows(rows);
            if (scrollDown) {
                scrollDown = false;
                phone.afterLayout(list::scrollToBottom);
            }
        }

        private UiKit.Row commentRow(S2C.GramCommentEntry k) {
            Component text = Component.empty().append(PhoneFont.bold(Component.literal(k.name()))).append(" " + k.text());
            return new UiKit.Row() {
                private List<FormattedCharSequence> lines(int width) {
                    return font.split(text, width - (k.canDelete() ? 14 : 2));
                }

                public int height(int width) {
                    return lines(width).size() * 10 + 9;
                }

                public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                    int yy = y;
                    for (FormattedCharSequence l : lines(width)) {
                        g.text(font, l, x + 2, yy, UiKit.TEXT, false);
                        yy += 10;
                    }
                    g.pose().pushMatrix();
                    g.pose().translate(x + 2, yy);
                    g.pose().scale(0.8f, 0.8f);
                    g.text(font, NotificationsApp.ago(k.time()), 0, 0, UiKit.TEXT_3, false);
                    g.pose().popMatrix();
                    if (k.canDelete()) g.text(font, "×", x + width - 8, y, hovered && mx > width - 12 ? UiKit.RED : UiKit.TEXT_3, false);
                }

                public boolean clickable() {
                    return k.canDelete();
                }

                public void click(int mx, int my, int width) {
                    if (mx > width - 12 && my < 10) ClientPlayNetworking.send(new C2S.GramDelete(post.id(), k.id()));
                }
            };
        }

        @Override
        protected void buildBottom(LinearLayout bottom) {
            LinearLayout input = LinearLayout.horizontal().spacing(3);
            input.addChild(field("comment", w - 22 - 3, Component.translatable("smartphone.gram.comment_hint"), 150, this::send));
            input.addChild(new UiKit.Button(22, 18, Component.literal("↑"), UiKit.Style.FILLED, UiKit.BLUE, this::send).radius(9));
            bottom.addChild(input);
            if (focusKey == null) focusKey = "comment";
        }

        private void send() {
            String text = text("comment");
            if (text.isEmpty()) return;
            ClientPlayNetworking.send(new C2S.GramComment(post.id(), text));
            fields.put("comment", "");
            focusKey = "comment";
            scrollDown = true;
            phone.refresh();
        }

        @Override
        protected void onUpdate(PhoneScreen.Update update) {
            if (update == PhoneScreen.Update.GRAM) {
                scrollDown = true;
                phone.refresh();
            }
        }
    }

    // ------------------------------------------------------------------ posting

    /** A caption for the photo you picked, then post. */
    public static class NewPost extends PhoneApp {
        private final long photo;

        public NewPost(long photo) {
            this.photo = photo;
        }

        @Override
        public String id() {
            return "blockgram";
        }

        @Override
        public java.util.function.Supplier<PhoneApp> reopener() {
            return null;
        }

        @Override
        protected void build(LinearLayout col) {
            header(col, Component.translatable("smartphone.gram.new_title"), null);
            int side = Math.min(w, Math.max(40, h - 96)); // room left for the caption field and the button
            col.addChild(new UiKit.Canvas(w, side, (g, x, y, cw, ch, hov, mx, my) -> {
                PhotoCache.Photo p = PhotoCache.get(photo);
                int px = x + (cw - side) / 2;
                if (p == null) {
                    g.fill(px, y, px + side, y + side, UiKit.SURFACE_2);
                    return;
                }
                int s = Math.min(p.width(), p.height());
                g.blit(RenderPipelines.GUI_TEXTURED, p.texture(), px, y, (p.width() - s) / 2f, (p.height() - s) / 2f, side, side, s, s, p.width(), p.height());
            }));
            col.addChild(field("caption", w, Component.translatable("smartphone.gram.caption_hint"), 200, this::post));
            col.addChild(new UiKit.Button(w, 18, Component.translatable("smartphone.gram.share"), UiKit.Style.FILLED, UiKit.PINK, this::post));
        }

        private void post() {
            ClientPlayNetworking.send(new C2S.GramPost(photo, text("caption")));
            phone.back();
        }

        @Override
        protected void onUpdate(PhoneScreen.Update update) {
            if (update == PhoneScreen.Update.PHOTO) phone.refresh();
        }
    }
}
