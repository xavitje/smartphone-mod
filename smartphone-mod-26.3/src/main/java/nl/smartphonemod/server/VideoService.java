package nl.smartphonemod.server;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.Conv;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Short videos from the camera (up to 15 seconds at 10 frames per second, as a series of small JPEGs). Stored like
 * photos: on the server, newest {@code maxVideosPerPlayer} per player, visible to the owner and to whoever received
 * one in a conversation.
 */
public final class VideoService {
    public static final int MAX_FRAMES = 200, MAX_SIDE = 320;

    private VideoService() {}

    /** Parsed header of a video; {@code null} when the bytes are not a valid video. */
    record Info(int width, int height, int fps, int frames, byte[] firstFrame) {}

    /** Checks the container and every frame's JPEG header (cheap: no frame is decoded except the first one's size). */
    static Info parse(byte[] data) {
        if (data == null || data.length < 24 || data.length > C2S.MAX_VIDEO_BYTES) return null;
        ByteBuffer b = ByteBuffer.wrap(data);
        if (b.getInt() != 0x53505631) return null; // "SPV1"
        int w = b.getInt(), h = b.getInt(), fps = b.getInt(), n = b.getInt();
        if (w < 16 || h < 16 || w > MAX_SIDE || h > MAX_SIDE || fps < 1 || fps > 20 || n < 1 || n > MAX_FRAMES) return null;
        byte[] first = null;
        for (int i = 0; i < n; i++) {
            if (b.remaining() < 4) return null;
            int len = b.getInt();
            if (len < 4 || len > b.remaining()) return null;
            int at = b.position();
            if ((data[at] & 0xFF) != 0xFF || (data[at + 1] & 0xFF) != 0xD8) return null;
            if (i == 0) first = Arrays.copyOfRange(data, at, at + len);
            b.position(at + len);
        }
        if (b.hasRemaining()) return null;
        if (!jpegSizeOk(first, w, h)) return null;
        return new Info(w, h, fps, n, first);
    }

    private static boolean jpegSizeOk(byte[] jpeg, int w, int h) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(jpeg))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return false;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return reader.getWidth(0) == w && reader.getHeight(0) == h;
            } finally {
                reader.dispose();
            }
        } catch (Exception e) {
            return false;
        }
    }

    public static void upload(ServerPlayer player, byte[] data) {
        if (!Cooldowns.tryUse(player.getUUID(), "video", 5000)) return;
        int max = PhoneServer.config().maxVideosPerPlayer;
        if (max <= 0) return;
        UUID me = player.getUUID();
        PhoneServer.then(PhoneServer.db().transaction(tx -> {
            Info info = parse(data); // on the database thread: keeps the server tick free
            if (info == null) {
                SmartphoneMod.LOGGER.warn("Rejected an invalid video from {}", me);
                return 0L;
            }
            try (PreparedStatement ps = tx.prepareStatement("INSERT INTO videos(owner, data, thumb, frames, fps, ts) VALUES (?,?,?,?,?,?)")) {
                ps.setString(1, me.toString());
                ps.setBytes(2, data);
                ps.setBytes(3, info.firstFrame());
                ps.setInt(4, info.frames());
                ps.setInt(5, info.fps());
                ps.setLong(6, System.currentTimeMillis());
                ps.executeUpdate();
            }
            long id;
            try (PreparedStatement ps = tx.prepareStatement("SELECT last_insert_rowid()"); ResultSet rs = ps.executeQuery()) {
                rs.next();
                id = rs.getLong(1);
            }
            try (PreparedStatement ps = tx.prepareStatement("""
                    DELETE FROM videos WHERE owner = ?1 AND id NOT IN
                        (SELECT id FROM videos WHERE owner = ?1 ORDER BY id DESC LIMIT ?2)""")) {
                ps.setString(1, me.toString());
                ps.setInt(2, max);
                ps.executeUpdate();
            }
            return id;
        }), player, (p, id) -> PhotoService.gallery(p, 0, 0, id));
    }

    static List<S2C.VideoEntry> list(Connection c, UUID owner) throws SQLException {
        List<S2C.VideoEntry> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT id, frames, fps FROM videos WHERE owner = ? ORDER BY id DESC")) {
            ps.setString(1, owner.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new S2C.VideoEntry(rs.getLong(1), rs.getInt(2), rs.getInt(3)));
            }
        }
        return out;
    }

    public static void delete(ServerPlayer player, long id) {
        UUID me = player.getUUID();
        PhoneServer.then(PhoneServer.db().transaction(tx -> {
            try (PreparedStatement ps = tx.prepareStatement("DELETE FROM videos WHERE id = ? AND owner = ?")) {
                ps.setLong(1, id);
                ps.setString(2, me.toString());
                ps.executeUpdate();
            }
            return null;
        }), player, (p, x) -> PhotoService.gallery(p, 0));
    }

    /** Sends a video (or its thumbnail) to its owner or to someone who received it in a conversation. */
    public static void request(ServerPlayer player, long id, boolean thumb) {
        if (!Cooldowns.tryUse(player.getUUID(), "video_req_" + id + thumb, 1000)) return;
        UUID me = player.getUUID();
        PhoneServer.then(PhoneServer.db().submit(c -> {
            if (!canSee(c, me, id)) return null;
            try (PreparedStatement ps = c.prepareStatement("SELECT " + (thumb ? "thumb" : "data") + " FROM videos WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getBytes(1) : null;
                }
            }
        }), player, (p, data) -> {
            if (data != null) ServerPlayNetworking.send(p, new S2C.VideoData(id, thumb, data));
        });
    }

    /** Puts one of your videos in a conversation (as a video card). */
    public static void share(ServerPlayer player, Conv conv, long id) {
        UUID me = player.getUUID();
        PhoneServer.then(PhoneServer.db().submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT frames, fps FROM videos WHERE id = ? AND owner = ?")) {
                ps.setLong(1, id);
                ps.setString(2, me.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? id + "|" + rs.getInt(1) + "|" + rs.getInt(2) : null;
                }
            }
        }), player, (p, data) -> {
            if (data != null) MessageService.shareVideo(p, conv, data);
        });
    }

    private static boolean canSee(Connection c, UUID me, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM videos WHERE id = ? AND owner = ?")) {
            ps.setLong(1, id);
            ps.setString(2, me.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return true;
            }
        }
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT 1 FROM messages m WHERE m.kind = 3 AND m.data LIKE ?1 AND (
                    (m.group_id = 0 AND (m.sender = ?2 OR m.recipient = ?2))
                    OR (m.group_id > 0 AND EXISTS (SELECT 1 FROM group_members g WHERE g.group_id = m.group_id AND g.uuid = ?2)))
                LIMIT 1""")) {
            ps.setString(1, id + "|%");
            ps.setString(2, me.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
