package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.ClientPhoneState;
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
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Blockgram, in the style of Instagram: a tab bar with Home (posts from everyone, people you don't follow yet marked
 * "suggested", plus people to follow), Search (players and posts, an explore grid when empty), + (post a photo) and
 * your Profile (bio, counts, a grid of your posts). Tapping a name opens that player's profile; a grid photo opens the
 * post. Like with the heart or a double tap on the photo; comments in {@link Comments}.
 */
public class BlockgramApp extends PhoneApp {
    private static final int PINK = 0xFFE1306C, ORANGE = 0xFFF77737, PURPLE = 0xFF833AB4;

    // ------------------------------------------------------------------ what the server sent

    /** A list of posts per "mode:key" (0 home, 2 profile, 3 search). */
    private record Page(List<S2C.GramEntry> posts, boolean more, Optional<S2C.GramProfile> info) {}

    private static final Map<String, Page> PAGES = new HashMap<>();
    private static final Map<Long, S2C.GramComments> COMMENTS = new HashMap<>();
    private static final Map<String, List<S2C.GramUser>> USERS = new HashMap<>();
    /** Who liked, commented and followed (null until asked). */
    private static List<S2C.GramActivityEntry> activity;

    public static void receive(S2C.GramFeed f) {
        String key = f.mode() + ":" + f.profile();
        Page old = PAGES.get(key);
        List<S2C.GramEntry> posts = new ArrayList<>(f.append() && old != null ? old.posts() : List.of());
        posts.addAll(f.posts());
        PAGES.put(key, new Page(posts, f.more(), f.info().isPresent() ? f.info() : old == null ? Optional.empty() : old.info()));
    }

    public static void receive(S2C.GramComments c) {
        patch(c.id(), e -> c.post().orElse(null)); // fresh counts, or gone
        COMMENTS.put(c.id(), c);
    }

    public static void receive(S2C.GramUsers u) {
        USERS.put(u.query(), u.users());
    }

    public static void receive(S2C.GramActivity a) {
        activity = a.list();
    }

    public static void reset() {
        activity = null;
        PAGES.clear();
        COMMENTS.clear();
        USERS.clear();
    }

    /** Changes a post in every list (a like, a deletion) before the server answers; null removes it. */
    private static void patch(long id, java.util.function.UnaryOperator<S2C.GramEntry> change) {
        COMMENTS.computeIfPresent(id, (k, c) -> new S2C.GramComments(id, c.post().map(change), c.comments()));
        PAGES.replaceAll((k, page) -> {
            List<S2C.GramEntry> posts = new ArrayList<>();
            for (S2C.GramEntry e : page.posts()) {
                S2C.GramEntry n = e.id() == id ? change.apply(e) : e;
                if (n != null) posts.add(n);
            }
            return new Page(posts, page.more(), page.info());
        });
    }

    private static S2C.GramEntry find(long id) {
        for (Page p : PAGES.values()) for (S2C.GramEntry e : p.posts()) if (e.id() == id) return e;
        return COMMENTS.containsKey(id) ? COMMENTS.get(id).post().orElse(null) : null;
    }

    /** Follow or unfollow, shown everywhere at once. */
    static void follow(String name, boolean follow) {
        UiKit.click();
        ClientPlayNetworking.send(new C2S.GramFollow(name, follow));
        PAGES.replaceAll((k, page) -> {
            List<S2C.GramEntry> posts = new ArrayList<>();
            for (S2C.GramEntry e : page.posts()) posts.add(e.owner().equals(name) ? e.withFollowed(follow) : e);
            return new Page(posts, page.more(), page.info().map(i -> i.name().equals(name) ? i.withFollowed(follow) : i));
        });
        USERS.replaceAll((k, list) -> list.stream().map(u -> u.name().equals(name)
                ? new S2C.GramUser(u.name(), Math.max(0, u.followers() + (follow ? 1 : -1)), u.posts(), follow) : u).toList());
    }

    // ------------------------------------------------------------------ drawing helpers

    /** The player's face from their skin when the game knows it (online), else a coloured letter. */
    static void face(GuiGraphicsExtractor g, int x, int y, int size, String name, boolean ring) {
        if (ring) {
            UiKit.circle(g, x + size / 2, y + size / 2, size / 2 + 2, PINK);
            UiKit.circle(g, x + size / 2 + 1, y + size / 2 - 1, size / 2 + 1, ORANGE);
            UiKit.circle(g, x + size / 2, y + size / 2, size / 2 + 1, UiKit.BG);
        }
        var conn = net.minecraft.client.Minecraft.getInstance().getConnection();
        var info = conn == null ? null : conn.getPlayerInfo(name);
        if (info == null) {
            UiKit.avatar(g, x, y, size, name, false);
            return;
        }
        Identifier skin = info.getSkin().body().texturePath();
        int inset = Math.max(1, size / 7); // a square face inside the round ring
        int s = size - 2 * inset;
        g.blit(GuiPipeline.TEXTURED, skin, x + inset, y + inset, 8, 8, s, s, 8, 8, 64, 64);
        g.blit(GuiPipeline.TEXTURED, skin, x + inset, y + inset, 40, 8, s, s, 8, 8, 64, 64);
    }

    static void heart(GuiGraphicsExtractor g, int x, int y, boolean filled, int color) {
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

    static void bubble(GuiGraphicsExtractor g, int x, int y, int color, int bg) {
        UiKit.roundRect(g, x, y, 10, 8, 4, color);
        UiKit.roundRect(g, x + 1, y + 1, 8, 6, 3, bg);
        g.fill(x + 1, y + 7, x + 3, y + 9, color);
    }

    private static void icon(GuiGraphicsExtractor g, int tab, int cx, int cy, boolean on) {
        int c = on ? UiKit.TEXT : UiKit.TEXT_2;
        switch (tab) {
            case 0 -> { // house
                for (int i = 0; i < 5; i++) g.fill(cx - i - 1, cy - 4 + i, cx + i + 1, cy - 3 + i, c);
                g.fill(cx - 4, cy + 1, cx + 4, cy + 5, c);
                if (!on) g.fill(cx - 3, cy + 1, cx + 3, cy + 4, UiKit.BG);
                g.fill(cx - 1, cy + 2, cx + 1, cy + 5, on ? UiKit.BG : c);
            }
            case 1 -> { // magnifier
                UiKit.circle(g, cx - 1, cy - 1, 4, c);
                UiKit.circle(g, cx - 1, cy - 1, on ? 2 : 3, UiKit.BG);
                for (int i = 0; i < 3; i++) g.fill(cx + 2 + i, cy + 2 + i, cx + 4 + i, cy + 4 + i, c);
            }
            case 2 -> { // plus in a rounded square
                UiKit.roundRect(g, cx - 5, cy - 5, 10, 10, 3, c);
                UiKit.roundRect(g, cx - 4, cy - 4, 8, 8, 2, UiKit.BG);
                g.fill(cx - 2, cy, cx + 3, cy + 1, c);
                g.fill(cx, cy - 2, cx + 1, cy + 3, c);
            }
            default -> { // you
                String me = net.minecraft.client.Minecraft.getInstance().player == null ? "" : net.minecraft.client.Minecraft.getInstance().player.getName().getString();
                if (on) UiKit.circle(g, cx, cy, 6, c);
                face(g, cx - 5, cy - 5, 10, me, false);
            }
        }
    }

    /** A pill-shaped Follow / Following button. */
    static void followPill(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, int x, int y, int w, boolean followed) {
        UiKit.roundRect(g, x, y, w, 12, 4, followed ? UiKit.SURFACE_2 : UiKit.BLUE);
        Component t = PhoneFont.bold(Component.translatable(followed ? "smartphone.gram.following_btn" : "smartphone.gram.follow"));
        g.text(font, t, x + (w - font.width(t)) / 2, y + 2, followed ? UiKit.TEXT : UiKit.WHITE, false);
    }

    private void small(GuiGraphicsExtractor g, Component text, int x, int y, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.75f, 0.75f);
        g.text(font, text, 0, 0, color, false);
        g.pose().popMatrix();
    }

    // ------------------------------------------------------------------ the screen

    private final String profile;          // a player's profile, or null
    private final long single;             // one post (from a grid or a notification), or 0
    private int tab;                        // root only: 0 home, 1 search, 3 profile
    private String query = "";
    private final Set<String> asked = new HashSet<>();
    private long confirmDelete, lastTapPost, lastTapTime, heartPost, heartTime;

    public BlockgramApp() {
        this(null, 0);
    }

    /** A player's profile. */
    public BlockgramApp(String profile) {
        this(profile, 0);
    }

    /** One post. */
    public BlockgramApp(long single) {
        this(null, single);
    }

    private BlockgramApp(String profile, long single) {
        this.profile = profile;
        this.single = single;
    }

    @Override
    public String id() {
        return "blockgram";
    }

    private boolean root() {
        return profile == null && single == 0;
    }

    private String me() {
        return mc.player == null ? "" : mc.player.getName().getString();
    }

    /** Asks the server once per screen for a list. */
    private void ask(String key, Runnable send) {
        if (asked.add(key)) send.run();
    }

    private void feed(int mode, String key, long before) {
        ClientPlayNetworking.send(new C2S.GramFeed(mode, key, before));
    }

    @Override
    protected void build(LinearLayout col) {
        List<UiKit.Row> rows = new ArrayList<>();
        if (single != 0) {
            header(col, Component.translatable("smartphone.gram.post_title"), null);
            ask("post", () -> ClientPlayNetworking.send(new C2S.GramComment(single, ""))); // also brings the post itself
            S2C.GramEntry e = find(single);
            if (e != null) rows.add(new PostRow(e));
            else rows.add(UiKit.textRow(Component.translatable(COMMENTS.containsKey(single) ? "smartphone.gram.gone" : "smartphone.loading"), UiKit.TEXT_2));
        } else if (profile != null) {
            header(col, Component.literal(profile), null);
            profileRows(rows, profile);
        } else if (tab == 0) {
            col.addChild(new UiKit.Canvas(w, 20, (g, x, y, cw, ch, hov, mx, my) -> {
                int news = ClientPhoneState.gramNews;
                heart(g, x + cw - 14, y + 6, news > 0, news > 0 ? 0xFFFF3040 : UiKit.TEXT);
                if (news > 0) UiKit.textRight(g, Component.literal(news > 99 ? "99+" : Integer.toString(news)), x + cw - 17, y + 6, 0xFFFF3040);
                g.pose().pushMatrix();
                g.pose().translate(x + 1, y + 4);
                g.pose().scale(1.5f, 1.5f);
                g.text(font, PhoneFont.bold(Component.literal("Blockgram")), 0, 0, UiKit.TEXT, false);
                g.pose().popMatrix();
            }).onClick(() -> {
                UiKit.click();
                phone.open(new Activity());
            }));
            homeRows(rows);
        } else if (tab == 1) {
            col.addChild(field("q", w, Component.translatable("smartphone.gram.search_hint"), 32, () -> {
                query = text("q").strip();
                asked.removeIf(k -> k.startsWith("s:"));
                phone.refresh();
            }), s -> s.paddingTop(2).paddingBottom(4));
            searchRows(rows);
        } else {
            col.addChild(new UiKit.Canvas(w, 18, (g, x, y, cw, ch, hov, mx, my) ->
                    g.text(font, PhoneFont.bold(Component.literal(me())), x + 1, y + 4, UiKit.TEXT, false)));
            profileRows(rows, me());
        }
        UiKit.ScrollList list = list("l" + tab + (profile == null ? "" : profile) + query, 0, true);
        col.addChild(list);
        list.rows(rows);
    }

    private void homeRows(List<UiKit.Row> rows) {
        ask("home", () -> {
            feed(0, "", 0);
            ClientPlayNetworking.send(new C2S.GramSearch(""));
        });
        List<S2C.GramUser> suggest = USERS.getOrDefault("", List.of()).stream().filter(u -> !u.followed()).limit(3).toList();
        if (!suggest.isEmpty()) rows.add(new SuggestRow(suggest));
        postRows(rows, PAGES.get("0:"), 0, "", "smartphone.gram.empty");
    }

    private void searchRows(List<UiKit.Row> rows) {
        if (!query.isEmpty()) {
            ask("s:u" + query, () -> ClientPlayNetworking.send(new C2S.GramSearch(query)));
            List<S2C.GramUser> users = USERS.get(query);
            if (users != null) {
                rows.add(label("smartphone.gram.people"));
                if (users.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.gram.no_people"), UiKit.TEXT_3));
                for (S2C.GramUser u : users) rows.add(new UserRow(u));
                rows.add(label("smartphone.gram.posts_label"));
            }
        }
        ask("s:p" + query, () -> feed(3, query, 0));
        gridRows(rows, PAGES.get("3:" + query), 3, query, query.isEmpty() ? "smartphone.gram.empty" : "smartphone.gram.no_posts_found");
    }

    private void profileRows(List<UiKit.Row> rows, String name) {
        ask("p:" + name, () -> feed(2, name, 0));
        Page page = PAGES.get("2:" + name);
        if (page != null && page.info().isPresent()) rows.add(new ProfileRow(page.info().get()));
        gridRows(rows, page, 2, name, "smartphone.gram.empty_profile");
    }

    private void postRows(List<UiKit.Row> rows, Page page, int mode, String key, String empty) {
        if (page == null) {
            rows.add(UiKit.textRow(Component.translatable("smartphone.loading"), UiKit.TEXT_3));
            return;
        }
        if (page.posts().isEmpty()) rows.add(UiKit.textRow(Component.translatable(empty), UiKit.TEXT_2));
        for (S2C.GramEntry e : page.posts()) rows.add(new PostRow(e));
        more(rows, page, mode, key);
    }

    private void gridRows(List<UiKit.Row> rows, Page page, int mode, String key, String empty) {
        if (page == null) {
            rows.add(UiKit.textRow(Component.translatable("smartphone.loading"), UiKit.TEXT_3));
            return;
        }
        if (page.posts().isEmpty()) rows.add(UiKit.textRow(Component.translatable(empty), UiKit.TEXT_2));
        for (int i = 0; i < page.posts().size(); i += 3) rows.add(new GridRow(page.posts().subList(i, Math.min(i + 3, page.posts().size()))));
        more(rows, page, mode, key);
    }

    private void more(List<UiKit.Row> rows, Page page, int mode, String key) {
        if (!page.more() || page.posts().isEmpty()) return;
        long last = page.posts().get(page.posts().size() - 1).id();
        rows.add(new UiKit.ListRow(null, Component.translatable("smartphone.gram.more"), null, null, 0, () -> feed(mode, key, last)));
    }

    private UiKit.Row label(String key) {
        return new UiKit.Row() {
            public int height(int width) { return 14; }
            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                g.text(font, PhoneFont.bold(Component.translatable(key)), x + 2, y + 4, UiKit.TEXT, false);
            }
        };
    }

    /** The tab bar (root only). */
    @Override
    protected void buildBottom(LinearLayout bottom) {
        if (!root()) return;
        LinearLayout bar = LinearLayout.horizontal();
        int cw = w / 4;
        for (int i : new int[]{0, 1, 2, 3}) {
            UiKit.Canvas c = new UiKit.Canvas(i == 3 ? w - 3 * cw : cw, 20, (g, x, y, ww, hh, hov, mx, my) -> {
                g.fill(x, y, x + ww, y + 1, UiKit.SEPARATOR);
                icon(g, i, x + ww / 2, y + 11, tab == i);
            });
            c.onClick(() -> {
                UiKit.click();
                if (i == 2) {
                    phone.open(new PhotosApp(photo -> phone.open(new NewPost(photo))));
                    return;
                }
                if (tab == i && i == 0) {
                    asked.remove("home"); // tap Home again = refresh
                }
                if (i == 3) asked.remove("p:" + me());
                tab = i;
                phone.refresh();
            });
            bar.addChild(c);
        }
        bottom.addChild(bar);
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update == PhoneScreen.Update.GRAM || update == PhoneScreen.Update.PHOTO) phone.refresh();
    }

    // ------------------------------------------------------------------ rows

    /** "Suggested for you": up to three people with a Follow button. */
    private class SuggestRow implements UiKit.Row {
        private final List<S2C.GramUser> users;

        SuggestRow(List<S2C.GramUser> users) {
            this.users = users;
        }

        public int height(int width) {
            return 78;
        }

        public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
            g.text(font, PhoneFont.bold(Component.translatable("smartphone.gram.suggested")), x + 2, y + 2, UiKit.TEXT, false);
            int cw = (width - 4) / 3;
            for (int i = 0; i < users.size(); i++) {
                S2C.GramUser u = users.get(i);
                int cx = x + i * (cw + 2);
                UiKit.roundRect(g, cx, y + 13, cw, 62, 6, UiKit.SURFACE);
                face(g, cx + cw / 2 - 11, y + 18, 22, u.name(), false);
                String n = font.plainSubstrByWidth(u.name(), cw - 4);
                g.text(font, n, cx + (cw - font.width(n)) / 2, y + 43, UiKit.TEXT, false);
                followPill(g, font, cx + 3, y + 58, cw - 6, u.followed());
            }
        }

        public boolean clickable() {
            return true;
        }

        public void click(int mx, int my, int width) {
            int cw = (width - 4) / 3, i = mx / (cw + 2);
            if (i < 0 || i >= users.size() || my < 13) return;
            S2C.GramUser u = users.get(i);
            if (my >= 56) follow(u.name(), !u.followed());
            else phone.open(new BlockgramApp(u.name()));
            phone.refresh();
        }
    }

    /** A player found by search. */
    private class UserRow implements UiKit.Row {
        private final S2C.GramUser u;

        UserRow(S2C.GramUser u) {
            this.u = u;
        }

        public int height(int width) {
            return 24;
        }

        public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
            if (hovered) UiKit.roundRect(g, x, y, width, 24, 4, UiKit.SURFACE);
            face(g, x + 2, y + 3, 18, u.name(), false);
            g.text(font, PhoneFont.bold(Component.literal(u.name())), x + 24, y + 3, UiKit.TEXT, false);
            small(g, Component.translatable("smartphone.gram.user_line", u.followers(), u.posts()), x + 24, y + 14, UiKit.TEXT_2);
            followPill(g, font, x + width - 46, y + 6, 44, u.followed());
        }

        public boolean clickable() {
            return true;
        }

        public void click(int mx, int my, int width) {
            if (mx > width - 48) follow(u.name(), !u.followed());
            else phone.open(new BlockgramApp(u.name()));
            phone.refresh();
        }
    }

    /** Face with a ring, counts, name and bio, and Follow or Edit profile. */
    private class ProfileRow implements UiKit.Row {
        private final S2C.GramProfile p;

        ProfileRow(S2C.GramProfile p) {
            this.p = p;
        }

        private List<FormattedCharSequence> bio(int width) {
            return p.bio().isEmpty() ? List.of() : font.split(Component.literal(p.bio()), width - 4);
        }

        public int height(int width) {
            return 48 + bio(width).size() * 10 + 20; // name at 37, bio from 48, then the button
        }

        public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
            face(g, x + 4, y + 6, 26, p.name(), true);
            int cx = x + 36, step = (width - 36) / 3;
            stat(g, cx + step / 2, y + 9, p.posts(), "smartphone.gram.posts");
            stat(g, cx + step + step / 2, y + 9, p.followers(), "smartphone.gram.followers");
            stat(g, cx + 2 * step + step / 2, y + 9, p.following(), "smartphone.gram.following");
            g.text(font, PhoneFont.bold(Component.literal(p.name())), x + 2, y + 37, UiKit.TEXT, false);
            int by = y + 48;
            for (FormattedCharSequence l : bio(width)) {
                g.text(font, l, x + 2, by, UiKit.TEXT, false);
                by += 10;
            }
            if (p.me()) {
                UiKit.roundRect(g, x + 2, by + 2, width - 4, 13, 4, UiKit.SURFACE_2);
                UiKit.textCentered(g, PhoneFont.bold(Component.translatable("smartphone.gram.edit_profile")), x + width / 2, by + 5, UiKit.TEXT);
            } else {
                UiKit.roundRect(g, x + 2, by + 2, width - 4, 13, 4, p.followed() ? UiKit.SURFACE_2 : UiKit.BLUE);
                UiKit.textCentered(g, PhoneFont.bold(Component.translatable(p.followed() ? "smartphone.gram.following_btn" : "smartphone.gram.follow")),
                        x + width / 2, by + 5, p.followed() ? UiKit.TEXT : UiKit.WHITE);
            }
        }

        private void stat(GuiGraphicsExtractor g, int cx, int y, int n, String key) {
            Component num = PhoneFont.bold(Component.literal(Integer.toString(n)));
            g.text(font, num, cx - font.width(num) / 2, y, UiKit.TEXT, false);
            Component label = Component.translatable(key);
            small(g, label, cx - (int) (font.width(label) * 0.375f), y + 11, UiKit.TEXT_2);
        }

        public boolean clickable() {
            return true;
        }

        public void click(int mx, int my, int width) {
            if (my < height(width) - 20) return;
            if (p.me()) phone.open(new EditProfile(p.bio()));
            else {
                follow(p.name(), !p.followed());
                phone.refresh();
            }
        }
    }

    /** Three square photos; tap one to open the post. */
    private class GridRow implements UiKit.Row {
        private final List<S2C.GramEntry> posts;

        GridRow(List<S2C.GramEntry> posts) {
            this.posts = posts;
        }

        public int height(int width) {
            return (width - 2) / 3 + 1;
        }

        public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
            int side = (width - 2) / 3;
            for (int i = 0; i < posts.size(); i++) {
                int px = x + i * (side + 1);
                PhotoCache.Photo p = PhotoCache.get(posts.get(i).photo());
                if (p == null) g.fill(px, y, px + side, y + side, UiKit.SURFACE_2);
                else {
                    int s = Math.min(p.width(), p.height());
                    g.blit(GuiPipeline.TEXTURED, p.texture(), px, y, (p.width() - s) / 2f, (p.height() - s) / 2f, side, side, s, s, p.width(), p.height());
                }
                if (hovered && my >= 0 && mx >= px - x && mx < px - x + side) g.fill(px, y, px + side, y + side, 0x33FFFFFF);
            }
        }

        public boolean clickable() {
            return true;
        }

        public void click(int mx, int my, int width) {
            int i = mx / ((width - 2) / 3 + 1);
            if (i >= 0 && i < posts.size()) phone.open(new BlockgramApp(posts.get(i).id()));
        }
    }

    /** One post: face, name (and Follow), the square photo, heart and comment, likes, caption, comments link, time. */
    private class PostRow implements UiKit.Row {
        private final S2C.GramEntry e;

        PostRow(S2C.GramEntry e) {
            this.e = e;
        }

        private Component captionText() {
            return Component.empty().append(PhoneFont.bold(Component.literal(e.owner()))).append(" " + e.caption());
        }

        private List<FormattedCharSequence> caption(int width) {
            return e.caption().isEmpty() ? List.of() : font.split(captionText(), width - 4);
        }

        @Override
        public int height(int width) {
            return 20 + width + 14 + 11 + caption(width).size() * 10 + (e.comments() > 0 ? 10 : 0) + 10 + 6;
        }

        @Override
        public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
            boolean mine = e.owner().equals(me());
            face(g, x + 3, y + 4, 12, e.owner(), true);
            g.text(font, PhoneFont.bold(Component.literal(e.owner())), x + 21, y + 3, UiKit.TEXT, false);
            if (!e.followed() && !mine) {
                small(g, Component.translatable("smartphone.gram.suggested_short"), x + 21, y + 13, UiKit.TEXT_2);
                int nx = x + 23 + font.width(PhoneFont.bold(Component.literal(e.owner())));
                g.text(font, PhoneFont.bold(Component.translatable("smartphone.gram.follow")), nx, y + 3, UiKit.BLUE, false);
            }
            if (e.canDelete()) {
                Component del = confirmDelete == e.id() ? Component.translatable("smartphone.gram.delete_confirm") : Component.literal("•••");
                UiKit.textRight(g, del, x + width - 2, y + 6, confirmDelete == e.id() ? UiKit.RED : UiKit.TEXT);
            }
            int iy = y + 20;
            PhotoCache.Photo p = PhotoCache.get(e.photo());
            if (p == null) g.fill(x, iy, x + width, iy + width, UiKit.SURFACE_2);
            else {
                int s = Math.min(p.width(), p.height());
                g.blit(GuiPipeline.TEXTURED, p.texture(), x, iy, (p.width() - s) / 2f, (p.height() - s) / 2f, width, width, s, s, p.width(), p.height());
            }
            long since = System.currentTimeMillis() - heartTime;
            if (heartPost == e.id() && since < 700) { // the big heart after a double tap
                int a = (int) (255 * Math.min(1, (700 - since) / 300.0));
                float sc = 4f + Math.min(1, since / 150f);
                g.pose().pushMatrix();
                g.pose().translate(x + width / 2f - 4.5f * sc, iy + width / 2f - 4 * sc);
                g.pose().scale(sc, sc);
                heart(g, 0, 0, true, (a << 24) | 0xFFFFFF);
                g.pose().popMatrix();
            }
            int ay = iy + width + 4;
            heart(g, x + 2, ay, e.liked(), e.liked() ? 0xFFFF3040 : UiKit.TEXT);
            bubble(g, x + 16, ay, UiKit.TEXT, UiKit.BG);
            int ty = ay + 13;
            g.text(font, PhoneFont.bold(Component.translatable("smartphone.gram.likes", e.likes())), x + 2, ty, UiKit.TEXT, false);
            ty += 11;
            for (FormattedCharSequence line : caption(width)) {
                g.text(font, line, x + 2, ty, UiKit.TEXT, false);
                ty += 10;
            }
            if (e.comments() > 0) {
                g.text(font, Component.translatable("smartphone.gram.view_comments", e.comments()), x + 2, ty, UiKit.TEXT_3, false);
                ty += 10;
            }
            small(g, NotificationsApp.ago(e.time()), x + 2, ty + 1, UiKit.TEXT_3);
        }

        @Override
        public boolean clickable() {
            return true;
        }

        @Override
        public void click(int mx, int my, int width) {
            int iy = 20, ay = iy + width + 4;
            boolean mine = e.owner().equals(me());
            if (my < iy) {
                if (e.canDelete() && mx > width - 30) {
                    if (confirmDelete != e.id()) confirmDelete = e.id();
                    else {
                        ClientPlayNetworking.send(new C2S.GramDelete(e.id(), 0));
                        patch(e.id(), x -> null);
                        confirmDelete = 0;
                        if (single != 0) phone.back();
                    }
                } else if (!e.followed() && !mine && mx > 21 + font.width(PhoneFont.bold(Component.literal(e.owner())))
                        && mx < 25 + font.width(PhoneFont.bold(Component.literal(e.owner()))) + font.width(PhoneFont.bold(Component.translatable("smartphone.gram.follow")))) {
                    follow(e.owner(), true);
                } else if (profile == null || !profile.equals(e.owner())) {
                    phone.open(new BlockgramApp(e.owner()));
                }
            } else if (my < iy + width) {
                long now = System.currentTimeMillis();
                if (lastTapPost == e.id() && now - lastTapTime < 350) { // double tap: like (never unlike), with the big heart
                    heartPost = e.id();
                    heartTime = now;
                    if (!e.liked()) like(true);
                    lastTapPost = 0;
                } else {
                    lastTapPost = e.id();
                    lastTapTime = now;
                }
            } else if (my < ay + 11) {
                if (mx < 14) like(!e.liked());
                else if (mx < 30) phone.open(new Comments(e));
            } else {
                phone.open(new Comments(e));
            }
            phone.refresh();
        }

        private void like(boolean like) {
            UiKit.click();
            ClientPlayNetworking.send(new C2S.GramLike(e.id(), like));
            patch(e.id(), x -> x.withLike(like));
        }
    }

    // ------------------------------------------------------------------ activity

    /** The heart on Home: who liked and commented on your posts or followed you, newest first. */
    public static class Activity extends PhoneApp {
        private boolean requested;

        @Override
        public String id() {
            return "blockgram";
        }

        @Override
        protected void build(LinearLayout col) {
            header(col, Component.translatable("smartphone.gram.activity"), null);
            if (!requested) {
                requested = true;
                ClientPlayNetworking.send(C2S.GramActivity.INSTANCE);
            }
            UiKit.ScrollList list = list("activity", 2, true);
            col.addChild(list);
            List<UiKit.Row> rows = new ArrayList<>();
            if (activity == null) rows.add(UiKit.textRow(Component.translatable("smartphone.loading"), UiKit.TEXT_3));
            else if (activity.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.gram.activity_empty"), UiKit.TEXT_3));
            else for (S2C.GramActivityEntry a : activity) rows.add(new ActivityRow(a));
            list.rows(rows);
        }

        @Override
        protected void onUpdate(PhoneScreen.Update update) {
            if (update == PhoneScreen.Update.GRAM || update == PhoneScreen.Update.PHOTO) phone.refresh();
        }

        private class ActivityRow implements UiKit.Row {
            private final S2C.GramActivityEntry a;

            ActivityRow(S2C.GramActivityEntry a) {
                this.a = a;
            }

            private List<FormattedCharSequence> lines(int width) {
                Component text = Component.empty().append(PhoneFont.bold(Component.literal(a.name()))).append(" ")
                        .append(Component.translatable("smartphone.gram.activity." + a.kind(), a.text()));
                List<FormattedCharSequence> l = font.split(text, width - 26 - (a.photo() != 0 ? 24 : 0));
                return l.size() > 3 ? l.subList(0, 3) : l;
            }

            public int height(int width) {
                return Math.max(26, lines(width).size() * 10 + 14);
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                if (hovered || a.fresh()) UiKit.roundRect(g, x, y, width, height(width), 4, UiKit.SURFACE);
                face(g, x + 3, y + 4, 16, a.name(), false);
                int yy = y + 3;
                for (FormattedCharSequence l : lines(width)) {
                    g.text(font, l, x + 24, yy, UiKit.TEXT, false);
                    yy += 10;
                }
                g.pose().pushMatrix();
                g.pose().translate(x + 24, yy);
                g.pose().scale(0.75f, 0.75f);
                g.text(font, NotificationsApp.ago(a.time()), 0, 0, UiKit.TEXT_3, false);
                g.pose().popMatrix();
                PhotoCache.Photo p = a.photo() == 0 ? null : PhotoCache.get(a.photo());
                if (p != null) {
                    int s = Math.min(p.width(), p.height());
                    g.blit(GuiPipeline.TEXTURED, p.texture(), x + width - 23, y + 3, (p.width() - s) / 2f, (p.height() - s) / 2f, 20, 20, s, s, p.width(), p.height());
                }
            }

            public boolean clickable() {
                return true;
            }

            public void click(int mx, int my, int width) {
                phone.open(a.kind() == 2 ? new BlockgramApp(a.name()) : new BlockgramApp(a.post()));
            }
        }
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
            if (!post.caption().isEmpty()) rows.add(commentRow(post.owner(), post.caption(), post.time(), false, 0));
            if (c == null) rows.add(UiKit.textRow(Component.translatable("smartphone.loading"), UiKit.TEXT_3));
            else if (c.post().isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.gram.gone"), UiKit.TEXT_2));
            else if (c.comments().isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.gram.no_comments"), UiKit.TEXT_3));
            else for (S2C.GramCommentEntry k : c.comments()) rows.add(commentRow(k.name(), k.text(), k.time(), k.canDelete(), k.id()));
            list.rows(rows);
            if (scrollDown) {
                scrollDown = false;
                phone.afterLayout(list::scrollToBottom);
            }
        }

        private UiKit.Row commentRow(String name, String body, long time, boolean canDelete, long id) {
            Component text = Component.empty().append(PhoneFont.bold(Component.literal(name))).append(" " + body);
            return new UiKit.Row() {
                private List<FormattedCharSequence> lines(int width) {
                    return font.split(text, width - 24 - (canDelete ? 10 : 0));
                }

                public int height(int width) {
                    return Math.max(18, lines(width).size() * 10 + 10);
                }

                public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                    face(g, x + 1, y + 1, 14, name, false);
                    int yy = y;
                    for (FormattedCharSequence l : lines(width)) {
                        g.text(font, l, x + 20, yy, UiKit.TEXT, false);
                        yy += 10;
                    }
                    g.pose().pushMatrix();
                    g.pose().translate(x + 20, yy);
                    g.pose().scale(0.75f, 0.75f);
                    g.text(font, NotificationsApp.ago(time), 0, 0, UiKit.TEXT_3, false);
                    g.pose().popMatrix();
                    if (canDelete) g.text(font, "×", x + width - 8, y, hovered && mx > width - 12 ? UiKit.RED : UiKit.TEXT_3, false);
                }

                public boolean clickable() {
                    return canDelete;
                }

                public void click(int mx, int my, int width) {
                    if (mx > width - 12 && my < 10) ClientPlayNetworking.send(new C2S.GramDelete(post.id(), id));
                }
            };
        }

        @Override
        protected void buildBottom(LinearLayout bottom) {
            if (focusKey == null) focusKey = "comment";
            LinearLayout input = LinearLayout.horizontal().spacing(3);
            input.addChild(field("comment", w - 22 - 3, Component.translatable("smartphone.gram.comment_hint"), 150, this::send));
            input.addChild(new UiKit.Button(22, 18, Component.literal("↑"), UiKit.Style.FILLED, UiKit.BLUE, this::send).radius(9));
            bottom.addChild(input);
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

    // ------------------------------------------------------------------ posting and profile

    /** A caption for the photo you picked, then share. */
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
                g.blit(GuiPipeline.TEXTURED, p.texture(), px, y, (p.width() - s) / 2f, (p.height() - s) / 2f, side, side, s, s, p.width(), p.height());
            }));
            col.addChild(field("caption", w, Component.translatable("smartphone.gram.caption_hint"), 200, this::post), s -> s.paddingTop(4));
            col.addChild(new UiKit.Button(w, 18, Component.translatable("smartphone.gram.share"), UiKit.Style.FILLED, PINK, this::post));
        }

        private void post() {
            ClientPlayNetworking.send(new C2S.GramPost(photo, text("caption")));
            PAGES.remove("0:"); // the home feed comes again with the new post on top
            phone.back();
        }

        @Override
        protected void onUpdate(PhoneScreen.Update update) {
            if (update == PhoneScreen.Update.PHOTO) phone.refresh();
        }
    }

    /** Your profile text. */
    public static class EditProfile extends PhoneApp {
        private final String bio;

        public EditProfile(String bio) {
            this.bio = bio;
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
            header(col, Component.translatable("smartphone.gram.edit_profile"), null);
            if (!fields.containsKey("bio")) fields.put("bio", bio);
            col.addChild(new UiKit.Label(Component.translatable("smartphone.gram.bio"), UiKit.TEXT_2, w), s -> s.paddingTop(4));
            col.addChild(field("bio", w, Component.translatable("smartphone.gram.bio_hint"), 120, this::save));
            col.addChild(new UiKit.Button(w, 18, Component.translatable("smartphone.gram.save"), UiKit.Style.FILLED, UiKit.BLUE, this::save),
                    s -> s.paddingTop(4));
        }

        private void save() {
            ClientPlayNetworking.send(new C2S.GramBio(text("bio")));
            phone.back();
        }
    }
}
