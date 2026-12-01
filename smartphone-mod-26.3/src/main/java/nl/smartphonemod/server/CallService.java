package nl.smartphonemod.server;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Video calls between two players. The server only connects them and passes each side's frames (small JPEGs plus
 * where they look) on to the other side; nothing is stored except a line in the call history.
 */
public final class CallService {
    private CallService() {}

    /** Status in the call history: 0 answered, 1 missed, 2 declined, 3 not reached (offline, no phone, busy). */
    static final int ANSWERED = 0, MISSED = 1, DECLINED = 2, NOT_REACHED = 3;

    private static final class Call {
        final long id;
        final UUID caller, callee;
        final String callerName, calleeName;
        final boolean video;
        boolean voice;
        final long createdAt = System.currentTimeMillis();
        long answeredAt;
        long callerFrameAt, calleeFrameAt;

        Call(long id, ServerPlayer caller, ServerPlayer callee, boolean video) {
            this.id = id;
            this.video = video;
            this.caller = caller.getUUID();
            this.callee = callee.getUUID();
            this.callerName = caller.getName().getString();
            this.calleeName = callee.getName().getString();
        }

        boolean active() {
            return answeredAt > 0;
        }

        UUID other(UUID me) {
            return me.equals(caller) ? callee : caller;
        }
    }

    private static final Map<UUID, Call> CALLS = new HashMap<>();
    /** Starts at a random number so a client never confuses a new call with one from before a restart. */
    private static long nextId = (System.nanoTime() & 0xFFFFFFL) * 1000;
    private static int tick;

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Perf.timed("calls", CallService::tick)::accept);
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> s.execute(() -> left(h.getPlayer().getUUID())));
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> CALLS.clear());
    }

    public static boolean inCall(UUID player) {
        return CALLS.containsKey(player);
    }

    // ------------------------------------------------------------------ starting and answering

    public static void start(ServerPlayer caller, UUID target, boolean video) {
        if (!PhoneServer.config().callsEnabled) {
            update(caller, 0, target, "", S2C.CALL_ENDED, "smartphone.call.end.disabled", video);
            return;
        }
        if (target.equals(caller.getUUID()) || CALLS.containsKey(caller.getUUID())) return;
        ServerPlayer callee = PhoneServer.online(target);
        if (callee == null) {
            update(caller, 0, target, "", S2C.CALL_ENDED, "smartphone.call.end.offline", video);
            log(caller.getUUID(), target, NOT_REACHED, 0, video);
            return;
        }
        String name = callee.getName().getString();
        if (CALLS.containsKey(target)) {
            update(caller, 0, target, name, S2C.CALL_ENDED, "smartphone.call.end.busy", video);
            log(caller.getUUID(), target, NOT_REACHED, 0, video);
            return;
        }
        if (!PhoneServer.hasPhone(callee)) {
            update(caller, 0, target, name, S2C.CALL_ENDED, "smartphone.call.end.unreachable", video);
            log(caller.getUUID(), target, MISSED, 0, video);
            return;
        }
        Call call = new Call(nextId++, caller, callee, video);
        CALLS.put(call.caller, call);
        CALLS.put(call.callee, call);
        send(call.caller, call, S2C.CALL_OUTGOING, "");
        send(call.callee, call, S2C.CALL_INCOMING, "");
    }

    public static void answer(ServerPlayer player, long id, boolean accept) {
        Call call = CALLS.get(player.getUUID());
        if (call == null || call.id != id || call.active() || !player.getUUID().equals(call.callee)) return;
        if (!accept) {
            end(call, "smartphone.call.end.declined", "", DECLINED);
            return;
        }
        call.answeredAt = System.currentTimeMillis();
        CallVoice voice = CallVoice.Holder.get();
        if (voice != null) {
            try {
                call.voice = voice.connect(call.id, call.caller, call.callerName, call.callee, call.calleeName);
            } catch (RuntimeException e) {
                SmartphoneMod.LOGGER.warn("Could not connect the call's voice chat", e);
            }
        }
        send(call.caller, call, S2C.CALL_ACTIVE, "");
        send(call.callee, call, S2C.CALL_ACTIVE, "");
    }

    public static void hangUp(ServerPlayer player, long id) {
        Call call = CALLS.get(player.getUUID());
        if (call == null || call.id != id) return;
        boolean byCaller = player.getUUID().equals(call.caller);
        if (call.active()) {
            String other = "smartphone.call.end.hung_up";
            if (byCaller) end(call, "", other, ANSWERED);
            else end(call, other, "", ANSWERED);
        } else if (byCaller) {
            end(call, "", "smartphone.call.end.missed", MISSED); // the caller gave up
        } else {
            end(call, "smartphone.call.end.declined", "", DECLINED);
        }
    }

    // ------------------------------------------------------------------ during the call

    public static void frame(ServerPlayer player, long id, byte[] jpeg, float yaw, float pitch, int flags) {
        Call call = CALLS.get(player.getUUID());
        if (call == null || call.id != id || !call.active()) return;
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || jpeg.length > C2S.MAX_CALL_FRAME) return;
        if (jpeg.length > 0 && !isJpeg(jpeg)) return;
        long now = System.currentTimeMillis();
        int fps = Math.max(1, Math.min(10, PhoneServer.config().callMaxFps));
        long minGap = 700L / fps; // a little slack for frames that arrive in a bunch
        boolean fromCaller = player.getUUID().equals(call.caller);
        long last = fromCaller ? call.callerFrameAt : call.calleeFrameAt;
        if (now - last < minGap) return;
        if (fromCaller) call.callerFrameAt = now;
        else call.calleeFrameAt = now;
        ServerPlayer other = PhoneServer.online(call.other(player.getUUID()));
        if (other == null) return;
        ServerPlayNetworking.send(other, new S2C.CallFrame(call.id, jpeg, yaw, pitch, flags & 0x1F));
    }

    private static boolean isJpeg(byte[] b) {
        return b.length > 4 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
    }

    private static void tick(MinecraftServer server) {
        if (CALLS.isEmpty() || ++tick % 10 != 0) return;
        long now = System.currentTimeMillis();
        long ring = Math.max(5, PhoneServer.config().callRingSeconds) * 1000L;
        for (Call call : new ArrayList<>(new java.util.LinkedHashSet<>(CALLS.values()))) {
            if (!call.active() && now - call.createdAt > ring) {
                end(call, "smartphone.call.end.no_answer", "smartphone.call.end.missed", MISSED);
                continue;
            }
            for (UUID u : new UUID[]{call.caller, call.callee}) {
                ServerPlayer p = server.getPlayerList().getPlayer(u);
                if (p == null) {
                    left(u);
                    break;
                }
                if (!PhoneServer.hasPhone(p)) { // dropped or stored the phone
                    boolean caller = u.equals(call.caller);
                    String gone = "smartphone.call.end.lost";
                    end(call, caller ? "" : gone, caller ? gone : "", call.active() ? ANSWERED : MISSED);
                    break;
                }
            }
        }
    }

    private static void left(UUID player) {
        Call call = CALLS.get(player);
        if (call == null) return;
        boolean caller = player.equals(call.caller);
        String gone = "smartphone.call.end.left";
        if (call.active()) end(call, caller ? "" : gone, caller ? gone : "", ANSWERED);
        else end(call, caller ? "" : gone, caller ? "smartphone.call.end.missed" : gone, MISSED);
    }

    /** Ends a call: each side hears why (an empty reason = they did it themselves), and it goes into the history. */
    private static void end(Call call, String callerReason, String calleeReason, int status) {
        CALLS.remove(call.caller, call);
        CALLS.remove(call.callee, call);
        CallVoice voice = CallVoice.Holder.get();
        if (voice != null && call.active()) {
            try {
                voice.disconnect(call.id);
            } catch (RuntimeException e) {
                SmartphoneMod.LOGGER.warn("Could not end the call's voice chat", e);
            }
        }
        send(call.caller, call, S2C.CALL_ENDED, callerReason);
        send(call.callee, call, S2C.CALL_ENDED, calleeReason);
        int seconds = call.active() ? (int) ((System.currentTimeMillis() - call.answeredAt) / 1000) : 0;
        log(call.caller, call.callee, status, seconds, call.video);
    }

    private static void send(UUID to, Call call, int state, String reason) {
        ServerPlayer p = PhoneServer.online(to);
        if (p == null) return;
        boolean isCaller = to.equals(call.caller);
        ServerPlayNetworking.send(p, new S2C.CallUpdate(call.id, isCaller ? call.callee : call.caller,
                isCaller ? call.calleeName : call.callerName, state, reason, call.video, call.voice));
    }

    private static void update(ServerPlayer p, long id, UUID peer, String name, int state, String reason, boolean video) {
        ServerPlayNetworking.send(p, new S2C.CallUpdate(id, peer, name, state, reason, video, false));
    }

    // ------------------------------------------------------------------ history

    private static void log(UUID caller, UUID callee, int status, int seconds, boolean video) {
        if (!PhoneServer.isRunning()) return;
        long now = System.currentTimeMillis();
        PhoneServer.db().submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO calls(caller, callee, started, seconds, status, video) VALUES (?,?,?,?,?,?)")) {
                ps.setInt(6, video ? 1 : 0);
                ps.setString(1, caller.toString());
                ps.setString(2, callee.toString());
                ps.setLong(3, now);
                ps.setInt(4, seconds);
                ps.setInt(5, status);
                return ps.executeUpdate();
            }
        }).whenComplete((r, e) -> {
            if (e != null) SmartphoneMod.LOGGER.warn("Could not save a call in the history", e);
        });
    }

    public static void sendLog(ServerPlayer player) {
        if (!PhoneServer.isRunning()) return;
        String me = player.getUUID().toString();
        PhoneServer.then(PhoneServer.db().submit(c -> {
            List<S2C.CallEntry> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT c.caller, c.callee, c.started, c.seconds, c.status, COALESCE(a.name, '?'), c.video
                    FROM calls c JOIN accounts a ON a.uuid = CASE WHEN c.caller = ? THEN c.callee ELSE c.caller END
                    WHERE c.caller = ? OR c.callee = ? ORDER BY c.id DESC LIMIT 60""")) {
                ps.setString(1, me);
                ps.setString(2, me);
                ps.setString(3, me);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        boolean outgoing = me.equals(rs.getString(1));
                        UUID peer = PhoneDatabase.uuid(outgoing ? rs.getString(2) : rs.getString(1));
                        if (peer == null) continue;
                        out.add(new S2C.CallEntry(peer, rs.getString(6), outgoing, rs.getInt(5), rs.getLong(3), rs.getInt(4), rs.getInt(7) != 0));
                    }
                }
            }
            return out;
        }), player, (p, list) -> ServerPlayNetworking.send(p, new S2C.CallLog(list)));
    }
}
