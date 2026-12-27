package nl.smartphonemod.server;

import nl.smartphonemod.cctv.CctvPerms;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Blockgram: players post photos from their gallery with a caption; everyone on the server sees them in a feed,
 * can like and comment, and follow players. Posts are public to the server; the owner, or an admin
 * ({@value #ADMIN}), can delete them.
 */
public final class BlockgramService {
    public static final String ADMIN = "smartphone.blockgram.admin";
    static final int PAGE = 15, MAX_CAPTION = 200, MAX_COMMENT = 150, MAX_BIO = 120;
    /** Posts per player; the oldest goes when there are more (so posted photos can't fill the database). */
    static final int MAX_POSTS = 60;

    private BlockgramService() {}

    private static boolean admin(ServerPlayer p) {
        return CctvPerms.has(p, ADMIN);
    }

    private static String clean(String s, int max) {
        String t = s == null ? "" : s.replaceAll("[\\p{Cntrl}&&[^\n]]", "").strip();
        t = t.replaceAll("\n{3,}", "\n\n");
        return t.length() > max ? t.substring(0, max) : t;
    }

    // ---------------------------------------------------------------- reading

    public static void feed(ServerPlayer player, int mode, String profile, long before) {
        if (mode < 0 || mode > 3 || !Cooldowns.tryUse(player.getUUID(), "gram_feed", 250)) return;
        UUID me = player.getUUID();
        boolean admin = admin(player);
        PhoneServer.then(PhoneServer.db().submit(c -> {
            UUID target = null;
            Optional<S2C.GramProfile> info = Optional.empty();
            if (mode == 2) {
                target = PhoneDatabase.uuidByName(c, profile);
                if (target == null) return null;
                info = Optional.of(profileOf(c, me, target));
            }
            String words = mode == 3 ? like(profile) : null;
            String where = switch (mode) {
                case 1 -> "(p.owner = ?2 OR p.owner IN (SELECT followee FROM follows WHERE follower = ?2))";
                case 2 -> "p.owner = ?3";
                case 3 -> words == null ? "1" : "(p.caption LIKE ?3 ESCAPE '\\' OR a.name_lower LIKE ?3 ESCAPE '\\')";
                default -> "1";
            };
            List<S2C.GramEntry> posts = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT + " WHERE (?1 = 0 OR p.id < ?1) AND " + where
                    + " ORDER BY p.id DESC LIMIT " + (PAGE + 1))) {
                ps.setLong(1, Math.max(0, before));
                ps.setString(2, me.toString());
                if (target != null) ps.setString(3, target.toString()); // ?3 only exists in the profile and search queries
                if (words != null) ps.setString(3, words);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) posts.add(entry(rs, me, admin));
                }
            }
            boolean more = posts.size() > PAGE;
            if (more) posts.remove(posts.size() - 1);
            String key = mode == 2 ? info.get().name() : mode == 3 ? profile : "";
            return new S2C.GramFeed(mode, key, before > 0, more, posts, info);
        }), player, (p, feed) -> {
            if (feed != null) ServerPlayNetworking.send(p, feed);
        });
    }

    /** Columns: id, owner uuid, owner name, photo, caption, time, likes, liked by ?2, comments, ?2 follows the owner. */
    private static final String SELECT = """
            SELECT p.id, p.owner, COALESCE(a.name, '?'), p.photo_id, p.caption, p.ts,
                (SELECT COUNT(*) FROM post_likes l WHERE l.post_id = p.id),
                EXISTS (SELECT 1 FROM post_likes l WHERE l.post_id = p.id AND l.uuid = ?2),
                (SELECT COUNT(*) FROM post_comments k WHERE k.post_id = p.id),
                p.owner = ?2 OR EXISTS (SELECT 1 FROM follows f WHERE f.follower = ?2 AND f.followee = p.owner)
            FROM posts p LEFT JOIN accounts a ON a.uuid = p.owner""";

    private static S2C.GramEntry entry(ResultSet rs, UUID me, boolean admin) throws SQLException {
        String owner = rs.getString(2);
        return new S2C.GramEntry(rs.getLong(1), rs.getString(3), rs.getLong(4), rs.getString(5), rs.getLong(6),
                rs.getInt(7), rs.getInt(8) != 0, rs.getInt(9), admin || owner.equals(me.toString()), rs.getInt(10) != 0);
    }

    private static S2C.GramProfile profileOf(Connection c, UUID me, UUID target) throws SQLException {
        String t = target.toString();
        String bio = "";
        try (PreparedStatement ps = c.prepareStatement("SELECT bio FROM gram_profiles WHERE uuid = ?")) {
            ps.setString(1, t);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) bio = rs.getString(1);
            }
        }
        return new S2C.GramProfile(PhoneDatabase.nameSync(c, target), bio,
                count(c, "SELECT COUNT(*) FROM posts WHERE owner = ?", t),
                count(c, "SELECT COUNT(*) FROM follows WHERE followee = ?", t),
                count(c, "SELECT COUNT(*) FROM follows WHERE follower = ?", t),
                count(c, "SELECT COUNT(*) FROM follows WHERE follower = '" + me + "' AND followee = ?", t) > 0,
                me.equals(target));
    }

    /** {@code %words%} for LIKE (lower case, wildcards escaped), or null for an empty search. */
    private static String like(String q) {
        String t = q == null ? "" : q.strip().toLowerCase(java.util.Locale.ROOT);
        return t.isEmpty() ? null : "%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    /** Players whose name contains {@code query}, most followed first; empty = people to follow (not yet followed, with posts). */
    public static void search(ServerPlayer player, String query) {
        if (!Cooldowns.tryUse(player.getUUID(), "gram_search", 250)) return;
        UUID me = player.getUUID();
        String words = like(query);
        PhoneServer.then(PhoneServer.db().submit(c -> {
            List<S2C.GramUser> users = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT a.name,
                        (SELECT COUNT(*) FROM follows f WHERE f.followee = a.uuid) AS fans,
                        (SELECT COUNT(*) FROM posts p WHERE p.owner = a.uuid) AS n,
                        EXISTS (SELECT 1 FROM follows f WHERE f.follower = ?1 AND f.followee = a.uuid) AS mine
                    FROM accounts a WHERE a.uuid != ?1""" + (words == null ? " AND NOT mine AND n > 0" : " AND a.name_lower LIKE ?2 ESCAPE '\\'")
                    + " ORDER BY fans DESC, n DESC, a.name_lower LIMIT " + (words == null ? 12 : 30))) {
                ps.setString(1, me.toString());
                if (words != null) ps.setString(2, words);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) users.add(new S2C.GramUser(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4) != 0));
                }
            }
            return new S2C.GramUsers(query == null ? "" : query, users);
        }), player, ServerPlayNetworking::send);
    }

    public static void bio(ServerPlayer player, String text) {
        if (!Cooldowns.tryUse(player.getUUID(), "gram_bio", 1000)) return;
        UUID me = player.getUUID();
        String bio = clean(text, MAX_BIO);
        String name = player.getName().getString();
        PhoneServer.then(PhoneServer.db().transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO gram_profiles(uuid, bio) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET bio = excluded.bio")) {
                ps.setString(1, me.toString());
                ps.setString(2, bio);
                ps.executeUpdate();
            }
            return true;
        }), player, (p, ok) -> feed(p, 2, name, 0));
    }

    private static int count(Connection c, String sql, String arg) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, arg);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** Comments of a post; a non-empty {@code text} is added first. */
    public static void comments(ServerPlayer player, long postId, String text) {
        String clean = clean(text, MAX_COMMENT);
        if (!clean.isEmpty() && !Cooldowns.tryUse(player.getUUID(), "gram_comment", 1500)) return;
        if (clean.isEmpty() && !Cooldowns.tryUse(player.getUUID(), "gram_comments", 250)) return;
        UUID me = player.getUUID();
        boolean admin = admin(player);
        String myName = player.getName().getString();
        PhoneServer.then(PhoneServer.db().transaction(c -> {
            S2C.GramEntry post = post(c, postId, me, admin);
            if (post == null) return new Object[]{new S2C.GramComments(postId, Optional.empty(), List.of()), null};
            Told notify = null;
            if (!clean.isEmpty()) {
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO post_comments(post_id, uuid, text, ts) VALUES (?,?,?,?)")) {
                    ps.setLong(1, postId);
                    ps.setString(2, me.toString());
                    ps.setString(3, clean);
                    ps.setLong(4, System.currentTimeMillis());
                    ps.executeUpdate();
                }
                notify = tell(c, ownerOf(c, postId), me, COMMENT, postId, lastId(c));
                post = post(c, postId, me, admin);
            }
            boolean ownsPost = post.canDelete(); // the post's owner or an admin may remove any comment under it
            List<S2C.GramCommentEntry> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT k.id, COALESCE(a.name, '?'), k.text, k.ts, k.uuid FROM post_comments k
                    LEFT JOIN accounts a ON a.uuid = k.uuid WHERE k.post_id = ? ORDER BY k.id DESC LIMIT 200""")) {
                ps.setLong(1, postId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(0, new S2C.GramCommentEntry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4),
                            ownsPost || rs.getString(5).equals(me.toString())));
                }
            }
            return new Object[]{new S2C.GramComments(postId, Optional.of(post), list), notify};
        }), player, (p, r) -> {
            ServerPlayNetworking.send(p, (S2C.GramComments) r[0]);
            if (r[1] instanceof Told t) t.send(Component.translatable("smartphone.gram.notify.comment", myName), Component.literal(clean), "post:" + postId);
        });
    }

    private static S2C.GramEntry post(Connection c, long id, UUID me, boolean admin) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT + " WHERE p.id = ?1")) {
            ps.setLong(1, id);
            ps.setString(2, me.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? entry(rs, me, admin) : null;
            }
        }
    }

    private static UUID ownerOf(Connection c, long postId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT owner FROM posts WHERE id = ?")) {
            ps.setLong(1, postId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? UUID.fromString(rs.getString(1)) : null;
            }
        }
    }

    // ---------------------------------------------------------------- activity (who liked, commented, followed)

    private static final int LIKE = 0, COMMENT = 1, FOLLOW = 2;

    /** Someone to tell about a new activity, and how many they have not seen yet. */
    private record Told(UUID owner, int news) {
        void send(Component title, Component body, String link) {
            PhoneServer.notify(owner, "blockgram", title, body, link);
            ServerPlayer p = PhoneServer.online(owner);
            if (p != null) ServerPlayNetworking.send(p, new S2C.GramNews(news, false));
        }
    }

    /** Remembers an activity, also for players who are offline. Null when there is nothing new to tell (liked before, or yourself). */
    private static Told tell(Connection c, UUID owner, UUID actor, int kind, long post, long comment) throws SQLException {
        if (owner == null || owner.equals(actor)) return null;
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT OR IGNORE INTO gram_activity(owner, actor, kind, post_id, comment_id, ts) VALUES (?,?,?,?,?,?)")) {
            ps.setString(1, owner.toString());
            ps.setString(2, actor.toString());
            ps.setInt(3, kind);
            ps.setLong(4, post);
            ps.setLong(5, comment);
            ps.setLong(6, System.currentTimeMillis());
            if (ps.executeUpdate() == 0) return null;
        }
        return new Told(owner, news(c, owner));
    }

    private static long lastId(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT last_insert_rowid()"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    /** Leaves out likes, comments and follows that were taken back. */
    private static final String STILL_THERE = " " + """
            AND CASE v.kind WHEN 0 THEN EXISTS (SELECT 1 FROM post_likes l WHERE l.post_id = v.post_id AND l.uuid = v.actor)
                WHEN 1 THEN EXISTS (SELECT 1 FROM post_comments k WHERE k.id = v.comment_id)
                ELSE EXISTS (SELECT 1 FROM follows f WHERE f.follower = v.actor AND f.followee = v.owner) END""";

    private static int news(Connection c, UUID owner) throws SQLException {
        return count(c, "SELECT COUNT(*) FROM gram_activity v WHERE v.owner = ? AND v.seen = 0" + STILL_THERE, owner.toString());
    }

    static void sendNews(ServerPlayer player, boolean login) {
        PhoneServer.then(PhoneServer.db().submit(c -> news(c, player.getUUID())), player,
                (p, n) -> ServerPlayNetworking.send(p, new S2C.GramNews(n, login)));
    }

    /** The last 50 activities; opening the list marks everything as seen. */
    public static void activity(ServerPlayer player) {
        if (!Cooldowns.tryUse(player.getUUID(), "gram_activity", 250)) return;
        UUID me = player.getUUID();
        PhoneServer.then(PhoneServer.db().transaction(c -> {
            List<S2C.GramActivityEntry> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT v.kind, COALESCE(a.name, '?'), v.post_id, COALESCE(p.photo_id, 0), COALESCE(k.text, ''), v.ts, v.seen
                    FROM gram_activity v LEFT JOIN accounts a ON a.uuid = v.actor LEFT JOIN posts p ON p.id = v.post_id
                    LEFT JOIN post_comments k ON k.id = v.comment_id WHERE v.owner = ?""" + STILL_THERE + " ORDER BY v.id DESC LIMIT 50")) {
                ps.setString(1, me.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(new S2C.GramActivityEntry(rs.getInt(1), rs.getString(2), rs.getLong(3), rs.getLong(4),
                            rs.getString(5), rs.getLong(6), rs.getInt(7) == 0));
                }
            }
            try (PreparedStatement ps = c.prepareStatement("UPDATE gram_activity SET seen = 1 WHERE owner = ? AND seen = 0")) {
                ps.setString(1, me.toString());
                ps.executeUpdate();
            }
            return new S2C.GramActivity(list);
        }), player, ServerPlayNetworking::send);
    }

    // ---------------------------------------------------------------- writing

    public static void post(ServerPlayer player, long photo, String caption) {
        if (!Cooldowns.tryUse(player.getUUID(), "gram_post", 5000)) {
            player.sendOverlayMessage(Component.translatable("smartphone.gram.slow_down"));
            return;
        }
        UUID me = player.getUUID();
        String text = clean(caption, MAX_CAPTION);
        PhoneServer.then(PhoneServer.db().transaction(c -> {
            if (!PhotoService.ownsPhoto(c, me, photo) || isPosted(c, photo)) return false;
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO posts(owner, photo_id, caption, ts) VALUES (?,?,?,?)")) {
                ps.setString(1, me.toString());
                ps.setLong(2, photo);
                ps.setString(3, text);
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            }
            List<Long> old = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id FROM posts WHERE owner = ? ORDER BY id DESC LIMIT -1 OFFSET " + MAX_POSTS)) {
                ps.setString(1, me.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) old.add(rs.getLong(1));
                }
            }
            for (long id : old) deletePost(c, id);
            return true;
        }), player, (p, ok) -> {
            p.sendOverlayMessage(Component.translatable(ok ? "smartphone.gram.posted" : "smartphone.gram.already_posted"));
            if (ok) feed(p, 0, "", 0);
        });
    }

    public static void like(ServerPlayer player, long postId, boolean like) {
        if (!Cooldowns.tryUse(player.getUUID(), "gram_like_" + postId, 400)) return;
        UUID me = player.getUUID();
        String myName = player.getName().getString();
        PhoneServer.then(PhoneServer.db().transaction(c -> {
            UUID owner = ownerOf(c, postId);
            if (owner == null) return null;
            boolean added;
            try (PreparedStatement ps = c.prepareStatement(like ? "INSERT OR IGNORE INTO post_likes(post_id, uuid) VALUES (?,?)"
                    : "DELETE FROM post_likes WHERE post_id = ? AND uuid = ?")) {
                ps.setLong(1, postId);
                ps.setString(2, me.toString());
                added = ps.executeUpdate() > 0 && like;
            }
            return added ? tell(c, owner, me, LIKE, postId, 0) : null;
        }), player, (p, told) -> {
            if (told != null) told.send(Component.translatable("smartphone.app.blockgram"), Component.translatable("smartphone.gram.notify.like", myName), "post:" + postId);
        });
    }

    /** Deletes a post (comment = 0) or a comment, if this player may: the post owner, the comment writer or an admin. */
    public static void delete(ServerPlayer player, long postId, long commentId) {
        if (!Cooldowns.tryUse(player.getUUID(), "gram_delete", 300)) return;
        UUID me = player.getUUID();
        boolean admin = admin(player);
        PhoneServer.then(PhoneServer.db().transaction(c -> {
            UUID owner = ownerOf(c, postId);
            if (owner == null) return false;
            boolean mine = owner.equals(me) || admin;
            if (commentId == 0) {
                if (!mine) return false;
                deletePost(c, postId);
                return true;
            }
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM post_comments WHERE id = ? AND post_id = ?"
                    + (mine ? "" : " AND uuid = ?"))) {
                ps.setLong(1, commentId);
                ps.setLong(2, postId);
                if (!mine) ps.setString(3, me.toString());
                ps.executeUpdate();
            }
            return false;
        }), player, (p, wasPost) -> {
            if (wasPost) p.sendOverlayMessage(Component.translatable("smartphone.gram.deleted"));
            else comments(p, postId, "");
        });
    }

    public static void follow(ServerPlayer player, String name, boolean follow) {
        if (!Cooldowns.tryUse(player.getUUID(), "gram_follow", 500)) return;
        UUID me = player.getUUID();
        String myName = player.getName().getString();
        PhoneServer.then(PhoneServer.db().transaction(c -> {
            UUID target = PhoneDatabase.uuidByName(c, name);
            if (target == null || target.equals(me)) return null;
            boolean added;
            try (PreparedStatement ps = c.prepareStatement(follow ? "INSERT OR IGNORE INTO follows(follower, followee) VALUES (?,?)"
                    : "DELETE FROM follows WHERE follower = ? AND followee = ?")) {
                ps.setString(1, me.toString());
                ps.setString(2, target.toString());
                added = ps.executeUpdate() > 0 && follow;
            }
            return added ? tell(c, target, me, FOLLOW, 0, 0) : null;
        }), player, (p, told) -> {
            if (told != null) told.send(Component.translatable("smartphone.app.blockgram"), Component.translatable("smartphone.gram.notify.follow", myName), "user:" + myName);
            feed(p, 2, name, 0);
        });
    }

    // ---------------------------------------------------------------- shared with the photo service

    static boolean isPosted(Connection c, long photo) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM posts WHERE photo_id = ?")) {
            ps.setLong(1, photo);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    static void deletePostsOfPhoto(Connection c, long photo) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM posts WHERE photo_id = ?")) {
            ps.setLong(1, photo);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ids.add(rs.getLong(1));
            }
        }
        for (long id : ids) deletePost(c, id);
    }

    private static void deletePost(Connection c, long id) throws SQLException {
        for (String sql : new String[]{"DELETE FROM post_likes WHERE post_id = ?", "DELETE FROM post_comments WHERE post_id = ?",
                "DELETE FROM gram_activity WHERE post_id = ?",                 "DELETE FROM posts WHERE id = ?"}) {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setLong(1, id);
                ps.executeUpdate();
            }
        }
    }
}
