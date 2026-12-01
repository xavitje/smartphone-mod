package nl.smartphonemod.server;

import nl.smartphonemod.network.Conv;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Direct messages and group chats. Works for offline recipients: messages wait in the database. */
public final class MessageService {
    private static final int THREAD_LIMIT = 60;
    private static final int MAX_GROUPS_PER_PLAYER = 20;

    private MessageService() {}

    // ---------------------------------------------------------------- contacts

    private record ContactRow(UUID uuid, String name, int unread, boolean friend) {}

    private record ContactsResult(List<ContactRow> contacts, List<S2C.GroupEntry> groups) {}

    public static void sendContacts(ServerPlayer player) {
        UUID me = player.getUUID();
        PhoneServer.then(PhoneServer.db().submit(c -> new ContactsResult(contacts(c, me), groups(c, me))), player, (p, r) -> {
            // Online status is only known on the server thread, so it is added here.
            List<S2C.ContactEntry> entries = r.contacts().stream()
                    .map(x -> new S2C.ContactEntry(x.uuid(), x.name(), PhoneServer.online(x.uuid()) != null, x.unread(), x.friend()))
                    .sorted(Comparator.comparing((S2C.ContactEntry x) -> x.unread() == 0)
                            .thenComparing(x -> !x.online())
                            .thenComparing(x -> x.name().toLowerCase(Locale.ROOT)))
                    .toList();
            ServerPlayNetworking.send(p, new S2C.Contacts(entries, r.groups()));
        });
    }

    private static List<ContactRow> contacts(Connection c, UUID me) throws SQLException {
        Map<String, Integer> unread = new HashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT sender, COUNT(*) FROM messages WHERE recipient = ? AND group_id = 0 AND is_read = 0 GROUP BY sender")) {
            ps.setString(1, me.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) unread.put(rs.getString(1), rs.getInt(2));
            }
        }
        Set<String> friends = new java.util.HashSet<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT friend FROM friends WHERE owner = ?")) {
            ps.setString(1, me.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) friends.add(rs.getString(1));
            }
        }
        List<ContactRow> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT uuid, name FROM accounts WHERE uuid <> ? ORDER BY last_seen DESC LIMIT 500")) {
            ps.setString(1, me.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    UUID u = PhoneDatabase.uuid(id);
                    if (u == null) continue;
                    out.add(new ContactRow(u, rs.getString(2), unread.getOrDefault(id, 0), friends.contains(id)));
                }
            }
        }
        return out;
    }

    private static List<S2C.GroupEntry> groups(Connection c, UUID me) throws SQLException {
        List<S2C.GroupEntry> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT g.id, g.name,
                       (SELECT COUNT(*) FROM group_members x WHERE x.group_id = g.id),
                       (SELECT COUNT(*) FROM messages m WHERE m.group_id = g.id AND m.id > gm.last_read AND m.sender <> ?1),
                       (SELECT COALESCE(MAX(m.id), 0) FROM messages m WHERE m.group_id = g.id)
                FROM chat_groups g JOIN group_members gm ON gm.group_id = g.id AND gm.uuid = ?1
                ORDER BY 5 DESC""")) {
            ps.setString(1, me.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new S2C.GroupEntry(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4)));
            }
        }
        return out;
    }

    static boolean isMember(Connection c, long group, UUID uuid) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM group_members WHERE group_id = ? AND uuid = ?")) {
            ps.setLong(1, group);
            ps.setString(2, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    static List<UUID> members(Connection c, long group) throws SQLException {
        List<UUID> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT uuid FROM group_members WHERE group_id = ?")) {
            ps.setLong(1, group);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) { UUID u = PhoneDatabase.uuid(rs.getString(1)); if (u != null) out.add(u); }
            }
        }
        return out;
    }

    private static String groupName(Connection c, long group) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM chat_groups WHERE id = ?")) {
            ps.setLong(1, group);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    // ---------------------------------------------------------------- threads

    private record ThreadResult(String title, List<UUID> members, List<String> memberNames, List<S2C.MessageEntry> messages, int markedRead) {}

    public static void openThread(ServerPlayer player, Conv conv) {
        UUID me = player.getUUID();
        if (!conv.isGroup() && conv.player().equals(me)) return;
        var db = PhoneServer.db();
        PhoneServer.then(db.transaction(tx -> conv.isGroup() ? groupThread(tx, me, conv.group()) : directThread(tx, me, conv.player())),
                player, (p, t) -> {
                    if (t == null) return; // unknown player or not a member: ignore
                    boolean online = conv.isGroup()
                            ? t.members().stream().anyMatch(u -> !u.equals(me) && PhoneServer.online(u) != null)
                            : PhoneServer.online(conv.player()) != null;
                    ServerPlayNetworking.send(p, new S2C.ChatThread(conv, t.title(), online, t.memberNames(), t.messages()));
                    PhoneServer.sendUnread(p, false); // opening marked messages as read
                    if (!conv.isGroup() && t.markedRead() > 0) { // read receipts: the other side may show "Read" now
                        ServerPlayer other = PhoneServer.online(conv.player());
                        if (other != null) ServerPlayNetworking.send(other, new S2C.ThreadRead(Conv.direct(me)));
                    }
                });
    }

    private static ThreadResult directThread(Connection tx, UUID me, UUID other) throws SQLException {
        String otherName = PhoneDatabase.nameSync(tx, other);
        if (otherName == null) return null;
        List<S2C.MessageEntry> messages = new ArrayList<>();
        String myName = PhoneDatabase.nameSync(tx, me);
        try (PreparedStatement ps = tx.prepareStatement("""
                SELECT sender, body, ts, photo_id, kind, data, is_read, id FROM messages
                WHERE group_id = 0 AND ((sender = ?1 AND recipient = ?2) OR (sender = ?2 AND recipient = ?1))
                  AND id NOT IN (SELECT message_id FROM message_hidden WHERE player = ?1)
                ORDER BY id DESC LIMIT ?3""")) {
            ps.setString(1, me.toString());
            ps.setString(2, other.toString());
            ps.setInt(3, THREAD_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    boolean mine = me.toString().equals(rs.getString(1));
                    messages.add(new S2C.MessageEntry(rs.getLong(8), mine, mine ? myName : otherName, rs.getString(2), rs.getLong(4), rs.getLong(3),
                            rs.getInt(5), rs.getString(6), mine && rs.getInt(7) == 1));
                }
            }
        }
        Collections.reverse(messages);
        int marked;
        try (PreparedStatement ps = tx.prepareStatement(
                "UPDATE messages SET is_read = 1 WHERE recipient = ? AND sender = ? AND group_id = 0 AND is_read = 0")) {
            ps.setString(1, me.toString());
            ps.setString(2, other.toString());
            marked = ps.executeUpdate();
        }
        return new ThreadResult(otherName, List.of(me, other), List.of(), messages, marked);
    }

    private static ThreadResult groupThread(Connection tx, UUID me, long group) throws SQLException {
        if (!isMember(tx, group, me)) return null;
        String name = groupName(tx, group);
        List<UUID> members = members(tx, group);
        List<String> memberNames = new ArrayList<>();
        for (UUID u : members) {
            String n = PhoneDatabase.nameSync(tx, u);
            if (n != null) memberNames.add(n);
        }
        memberNames.sort(String.CASE_INSENSITIVE_ORDER);
        List<S2C.MessageEntry> messages = new ArrayList<>();
        long maxId = 0;
        try (PreparedStatement ps = tx.prepareStatement("""
                SELECT m.id, m.sender, m.body, m.ts, m.photo_id, a.name, m.kind, m.data FROM messages m
                LEFT JOIN accounts a ON a.uuid = m.sender
                WHERE m.group_id = ? AND m.id NOT IN (SELECT message_id FROM message_hidden WHERE player = ?)
                ORDER BY m.id DESC LIMIT ?""")) {
            ps.setLong(1, group);
            ps.setString(2, me.toString());
            ps.setInt(3, THREAD_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    maxId = Math.max(maxId, rs.getLong(1));
                    boolean mine = me.toString().equals(rs.getString(2));
                    String sender = rs.getString(6);
                    messages.add(new S2C.MessageEntry(rs.getLong(1), mine, sender == null ? "?" : sender, rs.getString(3), rs.getLong(5), rs.getLong(4),
                            rs.getInt(7), rs.getString(8), false));
                }
            }
        }
        Collections.reverse(messages);
        try (PreparedStatement ps = tx.prepareStatement(
                "UPDATE group_members SET last_read = MAX(last_read, ?) WHERE group_id = ? AND uuid = ?")) {
            ps.setLong(1, maxId);
            ps.setLong(2, group);
            ps.setString(3, me.toString());
            ps.executeUpdate();
        }
        return new ThreadResult(name, members, memberNames, messages, 0);
    }

    // ---------------------------------------------------------------- sending

    private record Stored(String title, List<UUID> recipients, boolean photoOk) {}

    public static void send(ServerPlayer sender, Conv conv, String rawBody, long photoId) {
        String body = sanitize(rawBody, PhoneServer.config().maxMessageLength);
        if (body.isEmpty() && photoId <= 0) return;
        store(sender, conv, body, photoId, S2C.MessageEntry.TEXT, "");
    }

    /** Shares the sender's current position in a conversation, as a card with a "Navigate" button. */
    public static void shareLocation(ServerPlayer sender, Conv conv) {
        var pos = sender.blockPosition();
        String data = sender.level().dimension().identifier() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
        store(sender, conv, "📍 " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), 0, S2C.MessageEntry.LOCATION, data);
    }

    /** Lets the others in a conversation see "typing…" for a few seconds. */
    public static void typing(ServerPlayer sender, Conv conv) {
        UUID me = sender.getUUID();
        if (!Cooldowns.tryUse(me, "typing", 1500)) return;
        String name = sender.getName().getString();
        if (!conv.isGroup()) {
            ServerPlayer target = PhoneServer.online(conv.player());
            if (target != null) ServerPlayNetworking.send(target, new S2C.Typing(Conv.direct(me), name));
            return;
        }
        PhoneServer.then(PhoneServer.db().submit(c -> isMember(c, conv.group(), me) ? members(c, conv.group()) : List.<UUID>of()), sender, (p, members) -> {
            for (UUID u : members) {
                if (u.equals(me)) continue;
                ServerPlayer target = PhoneServer.online(u);
                if (target != null) ServerPlayNetworking.send(target, new S2C.Typing(conv, name));
            }
        });
    }

    /** Adds the card for a new payment request to the direct chat between requester and payer (inside the bank's transaction). */
    static void insertRequestCard(java.sql.Connection tx, UUID requester, UUID payer, long requestId, long amount, String memo) throws SQLException {
        try (PreparedStatement ps = tx.prepareStatement(
                "INSERT INTO messages(sender, recipient, body, ts, is_read, group_id, photo_id, kind, data) VALUES (?,?,?,?,0,0,0,?,?)")) {
            ps.setString(1, requester.toString());
            ps.setString(2, payer.toString());
            ps.setString(3, "◆ " + amount + (memo.isEmpty() ? "" : " · " + memo));
            ps.setLong(4, System.currentTimeMillis());
            ps.setInt(5, S2C.MessageEntry.PAY_REQUEST);
            ps.setString(6, requestId + "|" + amount + "|" + memo);
            ps.executeUpdate();
        }
    }

    /** A video card ({@code data} = "id|frames|fps", checked by VideoService). */
    static void shareVideo(ServerPlayer sender, Conv conv, String data) {
        store(sender, conv, "▶ Video", 0, S2C.MessageEntry.VIDEO, data);
    }

    private static void store(ServerPlayer sender, Conv conv, String body, long photoId, int kind, String data) {
        var cfg = PhoneServer.config();
        UUID me = sender.getUUID();
        if (!conv.isGroup() && conv.player().equals(me)) return;
        if (!Cooldowns.tryUse(me, "message", cfg.messageCooldownMs)) {
            sender.sendOverlayMessage(Component.translatable("smartphone.error.slow_down").withStyle(ChatFormatting.YELLOW));
            return;
        }

        long now = System.currentTimeMillis();
        PhoneServer.then(PhoneServer.db().transaction(tx -> {
            if (photoId > 0 && !PhotoService.ownsPhoto(tx, me, photoId)) return null; // only your own photos
            List<UUID> recipients;
            String title;
            if (conv.isGroup()) {
                if (!isMember(tx, conv.group(), me)) return null;
                title = groupName(tx, conv.group());
                recipients = members(tx, conv.group());
                recipients.remove(me);
            } else {
                title = PhoneDatabase.nameSync(tx, conv.player());
                if (title == null) return null; // nobody with that UUID has ever played here
                recipients = List.of(conv.player());
            }
            try (PreparedStatement ps = tx.prepareStatement(
                    "INSERT INTO messages(sender, recipient, body, ts, is_read, group_id, photo_id, kind, data) VALUES (?,?,?,?,?,?,?,?,?)")) {
                ps.setString(1, me.toString());
                ps.setString(2, conv.isGroup() ? "" : conv.player().toString());
                ps.setString(3, body);
                ps.setLong(4, now);
                ps.setInt(5, 0);
                ps.setLong(6, conv.isGroup() ? conv.group() : 0);
                ps.setLong(7, Math.max(0, photoId));
                ps.setInt(8, kind);
                ps.setString(9, data);
                ps.executeUpdate();
            }
            if (conv.isGroup()) { // the sender has obviously read their own message
                try (PreparedStatement ps = tx.prepareStatement(
                        "UPDATE group_members SET last_read = last_insert_rowid() WHERE group_id = ? AND uuid = ?")) {
                    ps.setLong(1, conv.group());
                    ps.setString(2, me.toString());
                    ps.executeUpdate();
                }
            }
            return new Stored(title, recipients, true);
        }), sender, (s, stored) -> {
            if (stored == null) return;
            openThread(s, conv); // refresh the sender's own conversation view
            // Deliver live to whoever is online; the rest find it at their next login.
            for (UUID r : stored.recipients()) {
                ServerPlayer target = PhoneServer.online(r);
                if (target != null) {
                    Conv theirs = conv.isGroup() ? conv : Conv.direct(me);
                    ServerPlayNetworking.send(target, new S2C.NewMessage(theirs, s.getName().getString(),
                            conv.isGroup() ? stored.title() : "", body, photoId > 0, now));
                }
            }
        });
    }

    // ---------------------------------------------------------------- deleting

    private record Deleted(Conv mine, List<UUID> others, Conv theirs) {}

    /**
     * Deletes a message. For yourself: it disappears from your view only (any message in a conversation you're in).
     * For everyone: only your own messages (not payment requests); it becomes "message deleted" for everybody.
     */
    public static void delete(ServerPlayer player, long id, boolean everyone) {
        UUID me = player.getUUID();
        PhoneServer.then(PhoneServer.db().transaction(tx -> {
            String sender, recipient;
            long group;
            int kind;
            try (PreparedStatement ps = tx.prepareStatement("SELECT sender, recipient, group_id, kind FROM messages WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;
                    sender = rs.getString(1);
                    recipient = rs.getString(2);
                    group = rs.getLong(3);
                    kind = rs.getInt(4);
                }
            }
            boolean mineMsg = me.toString().equals(sender);
            Conv conv;
            List<UUID> others = new ArrayList<>();
            if (group > 0) {
                if (!isMember(tx, group, me)) return null;
                conv = Conv.group(group);
                others.addAll(members(tx, group));
                others.remove(me);
            } else {
                if (!mineMsg && !me.toString().equals(recipient)) return null; // not your conversation
                UUID other = UUID.fromString(mineMsg ? recipient : sender);
                conv = Conv.direct(other);
                others.add(other);
            }
            if (everyone) {
                if (!mineMsg || kind == S2C.MessageEntry.PAY_REQUEST) return null;
                try (PreparedStatement ps = tx.prepareStatement(
                        "UPDATE messages SET body = '', photo_id = 0, kind = ?, data = '' WHERE id = ?")) {
                    ps.setInt(1, S2C.MessageEntry.DELETED);
                    ps.setLong(2, id);
                    ps.executeUpdate();
                }
                return new Deleted(conv, others, group > 0 ? conv : Conv.direct(me));
            }
            try (PreparedStatement ps = tx.prepareStatement("INSERT OR IGNORE INTO message_hidden(player, message_id) VALUES (?, ?)")) {
                ps.setString(1, me.toString());
                ps.setLong(2, id);
                ps.executeUpdate();
            }
            return new Deleted(conv, List.of(), null);
        }), player, (p, d) -> {
            if (d == null) return;
            openThread(p, d.mine());
            for (UUID u : d.others()) { // their open conversation refreshes itself
                ServerPlayer o = PhoneServer.online(u);
                if (o != null) ServerPlayNetworking.send(o, new S2C.ThreadRead(d.theirs()));
            }
        });
    }

    // ---------------------------------------------------------------- groups

    public static void createGroup(ServerPlayer player, String rawName, List<UUID> invited) {
        var cfg = PhoneServer.config();
        String name = sanitize(rawName, 24);
        if (name.isEmpty()) return;
        if (!Cooldowns.tryUse(player.getUUID(), "group", 2000)) return;
        UUID me = player.getUUID();
        Set<UUID> members = new LinkedHashSet<>();
        members.add(me);
        for (UUID u : invited) {
            if (members.size() >= cfg.maxGroupMembers) break;
            members.add(u);
        }
        PhoneServer.then(PhoneServer.db().transaction(tx -> {
            try (PreparedStatement ps = tx.prepareStatement("SELECT COUNT(*) FROM group_members WHERE uuid = ?")) {
                ps.setString(1, me.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && rs.getInt(1) >= MAX_GROUPS_PER_PLAYER) return -1L;
                }
            }
            long id;
            try (PreparedStatement ps = tx.prepareStatement("INSERT INTO chat_groups(name, owner, created) VALUES (?,?,?)")) {
                ps.setString(1, name);
                ps.setString(2, me.toString());
                ps.setLong(3, System.currentTimeMillis());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = tx.prepareStatement("SELECT last_insert_rowid()"); ResultSet rs = ps.executeQuery()) {
                rs.next();
                id = rs.getLong(1);
            }
            for (UUID u : members) {
                if (PhoneDatabase.nameSync(tx, u) == null) continue; // only real players
                try (PreparedStatement ps = tx.prepareStatement("INSERT OR IGNORE INTO group_members(group_id, uuid) VALUES (?,?)")) {
                    ps.setLong(1, id);
                    ps.setString(2, u.toString());
                    ps.executeUpdate();
                }
            }
            return id;
        }), player, (p, id) -> {
            if (id < 0) {
                p.sendOverlayMessage(Component.translatable("smartphone.messages.error.too_many_groups").withStyle(ChatFormatting.RED));
                return;
            }
            for (UUID u : members) {
                if (u.equals(me)) continue;
                PhoneServer.notify(u, "messages", Component.translatable("smartphone.notify.group_added_title", name),
                        Component.translatable("smartphone.notify.group_added_body", p.getName()));
            }
            sendContacts(p);
            openThread(p, Conv.group(id));
        });
    }

    /** Add someone to a group you are in, or leave a group (add=false). */
    public static void membership(ServerPlayer player, long group, UUID member, boolean add) {
        UUID me = player.getUUID();
        int max = PhoneServer.config().maxGroupMembers;
        PhoneServer.then(PhoneServer.db().transaction(tx -> {
            if (!isMember(tx, group, me)) return null;
            String name = groupName(tx, group);
            if (add) {
                if (PhoneDatabase.nameSync(tx, member) == null || members(tx, group).size() >= max) return null;
                try (PreparedStatement ps = tx.prepareStatement("INSERT OR IGNORE INTO group_members(group_id, uuid, last_read) VALUES (?,?,?)")) {
                    ps.setLong(1, group);
                    ps.setString(2, member.toString());
                    ps.setLong(3, 0);
                    ps.executeUpdate();
                }
            } else {
                try (PreparedStatement ps = tx.prepareStatement("DELETE FROM group_members WHERE group_id = ? AND uuid = ?")) {
                    ps.setLong(1, group);
                    ps.setString(2, me.toString());
                    ps.executeUpdate();
                }
                if (members(tx, group).isEmpty()) { // last one out removes the group
                    try (PreparedStatement ps = tx.prepareStatement("DELETE FROM chat_groups WHERE id = ?")) {
                        ps.setLong(1, group);
                        ps.executeUpdate();
                    }
                }
            }
            return name;
        }), player, (p, name) -> {
            if (name == null) return;
            if (add) {
                PhoneServer.notify(member, "messages", Component.translatable("smartphone.notify.group_added_title", name),
                        Component.translatable("smartphone.notify.group_added_body", p.getName()));
                openThread(p, Conv.group(group));
            } else {
                sendContacts(p);
            }
        });
    }

    /** Strips formatting codes and control characters, collapses whitespace and enforces the length limit. */
    static String sanitize(String raw, int maxLength) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxLength));
        boolean lastSpace = false;
        for (int i = 0; i < raw.length() && sb.length() < maxLength; i++) {
            char ch = raw.charAt(i);
            if (ch == '§') { i++; continue; } // § colour/format code + its argument
            if (Character.isISOControl(ch) || Character.isWhitespace(ch)) {
                if (!lastSpace && sb.length() > 0) sb.append(' ');
                lastSpace = true;
                continue;
            }
            sb.append(ch);
            lastSpace = false;
        }
        return sb.toString().strip();
    }
}
