package nl.smartphonemod.server;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.cctv.CctvPerms;
import nl.smartphonemod.network.S2C;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Jobs app: a player offers a reward for a job, another player takes it. The reward leaves the owner's account when
 * the job is posted and waits in the job itself, so a finished job can always be paid. Every step is one guarded UPDATE
 * in a transaction, so a job can never pay out twice.
 */
public final class JobService {
    public static final String ADMIN = "smartphone.jobs.admin";
    /** Job states. PAID and CANCELLED are final: the reward has left the job. */
    public static final int OPEN = 0, TAKEN = 1, REVIEW = 2, PAID = 3, CANCELLED = 4;
    /** What a player can do with a job ({@link #act}). */
    public static final int TAKE = 0, FINISH = 1, GIVE_UP = 2, PAY = 3, REJECT = 4, CANCEL = 5;
    public static final int MAX_TITLE = 40, MAX_BODY = 200;
    private static final int MAX_TAKEN = 3;
    private static final long DAY = 24L * 3600 * 1000;

    private JobService() {}

    record Job(long id, UUID owner, UUID worker, String title, long reward, int status, long changed) {}

    /** What happened: a status for the player, and optionally a notification for someone else. */
    record Result(String key, String arg, boolean ok, UUID tell, String tellKey, Job job) {
        static Result error(String key, String arg) {
            return new Result(key, arg, false, null, null, null);
        }
    }

    private static long waitMillis() {
        return PhoneServer.config().jobAnswerDays * DAY;
    }

    // ---------------------------------------------------------------- reading

    /** Open jobs, plus your own and the ones you do (also the last finished ones). Admins see every running job. */
    public static void send(ServerPlayer player, String statusKey, String statusArg, boolean ok) {
        UUID me = player.getUUID();
        boolean admin = CctvPerms.has(player, ADMIN);
        PhoneServer.then(PhoneServer.db().submit(c -> {
            List<S2C.JobEntry> jobs = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT j.id, j.title, j.body, j.reward, j.status, COALESCE(o.name, '?'), COALESCE(w.name, ''),
                        j.owner = ?1, COALESCE(j.worker = ?1, 0), j.changed, j.dim, j.x, j.y, j.z
                    FROM jobs j LEFT JOIN accounts o ON o.uuid = j.owner LEFT JOIN accounts w ON w.uuid = j.worker
                    WHERE j.status = 0 OR (j.status < 3 AND ?2) OR j.id IN
                        (SELECT id FROM jobs WHERE owner = ?1 OR worker = ?1 ORDER BY status >= 3, changed DESC LIMIT 30)
                    ORDER BY j.status >= 3, j.id DESC LIMIT 200""")) {
                ps.setString(1, me.toString());
                ps.setBoolean(2, admin);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        jobs.add(new S2C.JobEntry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getInt(5),
                                rs.getString(6), rs.getString(7), rs.getInt(8) != 0, rs.getInt(9) != 0, rs.getLong(10),
                                rs.getString(11), new BlockPos(rs.getInt(12), rs.getInt(13), rs.getInt(14))));
                    }
                }
            }
            return new S2C.JobData(jobs, admin, PhoneServer.config().jobAnswerDays, PhoneDatabase.balanceSync(c, me), statusKey, statusArg, ok);
        }), player, ServerPlayNetworking::send);
    }

    /** On login: jobs that wait for your answer (they pay themselves when you don't give one). */
    static void announceWaiting(ServerPlayer player) {
        PhoneServer.then(PhoneServer.db().submit(c -> count(c, "SELECT COUNT(*) FROM jobs WHERE owner = ? AND status = 2", player.getUUID())),
                player, (p, n) -> {
                    if (n > 0) PhoneServer.notify(p.getUUID(), "jobs", Component.translatable("smartphone.app.jobs"),
                            Component.translatable("smartphone.jobs.notify.waiting", n));
                });
    }

    private static int count(Connection c, String sql, UUID who) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, who.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    // ---------------------------------------------------------------- posting

    public static void create(ServerPlayer player, String rawTitle, String rawBody, long reward, boolean here) {
        var cfg = PhoneServer.config();
        String title = MessageService.sanitize(rawTitle, MAX_TITLE), body = MessageService.sanitize(rawBody, MAX_BODY);
        if (title.isEmpty()) {
            send(player, "smartphone.jobs.error.title", "", false);
            return;
        }
        if (reward <= 0 || reward > cfg.maxTransfer) {
            send(player, "smartphone.jobs.error.reward", Long.toString(cfg.maxTransfer), false);
            return;
        }
        UUID me = player.getUUID();
        if (!Cooldowns.tryUse(me, "job", 1000)) return;
        String name = player.getName().getString();
        String dim = here ? player.level().dimension().identifier().toString() : "";
        BlockPos pos = here ? player.blockPosition() : BlockPos.ZERO;
        PhoneServer.then(PhoneServer.db().transaction(tx -> post(tx, me, title, body, reward, dim, pos, cfg.maxJobsPerPlayer)), player, (p, error) -> {
            if (error != null) {
                send(p, error, error.endsWith("too_many") ? Integer.toString(cfg.maxJobsPerPlayer) : "", false);
                return;
            }
            send(p, "smartphone.jobs.posted", Long.toString(reward), true);
            if (!Cooldowns.tryUse(me, "job_announce", 60_000)) return; // one pop-up per minute, however many jobs
            for (ServerPlayer other : p.level().getServer().getPlayerList().getPlayers()) {
                if (other != p && PhoneServer.hasPhone(other)) {
                    PhoneServer.notify(other.getUUID(), "jobs", Component.translatable("smartphone.jobs.notify.new", name),
                            Component.literal(reward + " ◆ · " + title));
                }
            }
        });
    }

    /** Returns an error key, or null when the job is posted and paid for. */
    static String post(Connection tx, UUID me, String title, String body, long reward, String dim, BlockPos pos, int max) throws SQLException {
        if (count(tx, "SELECT COUNT(*) FROM jobs WHERE owner = ? AND status < 3", me) >= max) return "smartphone.jobs.error.too_many";
        if (!PhoneDatabase.debit(tx, me, reward)) return "smartphone.bank.error.insufficient";
        PhoneDatabase.log(tx, "JOB_HOLD", me, null, reward, 0, title);
        long now = System.currentTimeMillis();
        try (PreparedStatement ps = tx.prepareStatement(
                "INSERT INTO jobs(owner, title, body, reward, status, ts, changed, dim, x, y, z) VALUES (?,?,?,?,0,?,?,?,?,?,?)")) {
            ps.setString(1, me.toString());
            ps.setString(2, title);
            ps.setString(3, body);
            ps.setLong(4, reward);
            ps.setLong(5, now);
            ps.setLong(6, now);
            ps.setString(7, dim);
            ps.setInt(8, pos.getX());
            ps.setInt(9, pos.getY());
            ps.setInt(10, pos.getZ());
            ps.executeUpdate();
        }
        return null;
    }

    // ---------------------------------------------------------------- the steps of a job

    public static void act(ServerPlayer player, long id, int action) {
        UUID me = player.getUUID();
        if (!Cooldowns.tryUse(me, "job", 300)) return;
        boolean admin = CctvPerms.has(player, ADMIN);
        String name = player.getName().getString();
        long wait = waitMillis();
        PhoneServer.then(PhoneServer.db().transaction(tx -> step(tx, me, admin, id, action, System.currentTimeMillis(), wait)), player, (p, r) -> {
            send(p, r.key(), r.arg(), r.ok());
            if (r.tell() != null && !r.tell().equals(me)) {
                PhoneServer.notify(r.tell(), "jobs", Component.translatable(r.tellKey(), name, r.job().reward()),
                        Component.literal(r.job().title()), "job:" + id);
            }
        });
    }

    private static Job job(Connection tx, long id) throws SQLException {
        try (PreparedStatement ps = tx.prepareStatement("SELECT owner, worker, title, reward, status, changed FROM jobs WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Job(id, UUID.fromString(rs.getString(1)), PhoneDatabase.uuid(rs.getString(2)),
                        rs.getString(3), rs.getLong(4), rs.getInt(5), rs.getLong(6)) : null;
            }
        }
    }

    /** Runs on the DB thread, inside a transaction. */
    static Result step(Connection tx, UUID me, boolean admin, long id, int action, long now, long wait) throws SQLException {
        Job j = job(tx, id);
        if (j == null || j.status() >= PAID) return Result.error("smartphone.jobs.error.gone", "");
        boolean owner = j.owner().equals(me), worker = me.equals(j.worker()), busy = j.status() == TAKEN || j.status() == REVIEW;
        switch (action) {
            case TAKE -> {
                if (owner) return Result.error("smartphone.jobs.error.own", "");
                if (j.status() != OPEN) return Result.error("smartphone.jobs.error.taken", "");
                if (count(tx, "SELECT COUNT(*) FROM jobs WHERE worker = ? AND status IN (1, 2)", me) >= MAX_TAKEN) {
                    return Result.error("smartphone.jobs.error.busy", Integer.toString(MAX_TAKEN));
                }
                set(tx, j, TAKEN, me, now);
                return new Result("smartphone.jobs.took", "", true, j.owner(), "smartphone.jobs.notify.taken", j);
            }
            case FINISH -> {
                if (!worker || j.status() != TAKEN) return Result.error("smartphone.jobs.error.gone", "");
                set(tx, j, REVIEW, me, now);
                return new Result("smartphone.jobs.finished", "", true, j.owner(), "smartphone.jobs.notify.finished", j);
            }
            case GIVE_UP -> {
                if (!worker || !busy) return Result.error("smartphone.jobs.error.gone", "");
                set(tx, j, OPEN, null, now);
                return new Result("smartphone.jobs.gave_up", "", true, j.owner(), "smartphone.jobs.notify.gave_up", j);
            }
            case PAY -> {
                if (!(owner || admin) || !busy) return Result.error("smartphone.jobs.error.gone", "");
                pay(tx, j, now);
                return new Result("smartphone.jobs.paid", Long.toString(j.reward()), true, j.worker(), "smartphone.jobs.notify.paid", j);
            }
            case REJECT -> {
                if (!owner || j.status() != REVIEW) return Result.error("smartphone.jobs.error.gone", "");
                set(tx, j, TAKEN, j.worker(), now);
                return new Result("smartphone.jobs.rejected", "", true, j.worker(), "smartphone.jobs.notify.rejected", j);
            }
            case CANCEL -> {
                if (!(owner || admin)) return Result.error("smartphone.jobs.error.gone", "");
                // Someone may be working on it: the owner can only take it back when nothing happened for days.
                if (!admin && (j.status() == REVIEW || j.status() == TAKEN && now - j.changed() < wait)) {
                    return Result.error("smartphone.jobs.error.wait", Long.toString(wait / DAY));
                }
                set(tx, j, CANCELLED, j.worker(), now);
                PhoneDatabase.credit(tx, j.owner(), j.reward());
                PhoneDatabase.log(tx, "JOB_REFUND", null, j.owner(), j.reward(), 0, j.title());
                return new Result("smartphone.jobs.cancelled", Long.toString(j.reward()), true, j.worker(), "smartphone.jobs.notify.cancelled", j);
            }
            default -> {
                return Result.error("smartphone.jobs.error.gone", "");
            }
        }
    }

    private static void pay(Connection tx, Job j, long now) throws SQLException {
        set(tx, j, PAID, j.worker(), now);
        PhoneDatabase.credit(tx, j.worker(), j.reward());
        PhoneDatabase.log(tx, "JOB_PAY", null, j.worker(), j.reward(), 0, j.title());
    }

    /** Moves the job on from the state it was read in; anything else rolls the transaction back. */
    private static void set(Connection tx, Job j, int status, UUID worker, long now) throws SQLException {
        try (PreparedStatement ps = tx.prepareStatement("UPDATE jobs SET status = ?, worker = ?, changed = ? WHERE id = ? AND status = ?")) {
            ps.setInt(1, status);
            ps.setString(2, worker == null ? null : worker.toString());
            ps.setLong(3, now);
            ps.setLong(4, j.id());
            ps.setInt(5, j.status());
            if (ps.executeUpdate() != 1) throw new SQLException("Job " + j.id() + " changed concurrently");
        }
    }

    // ---------------------------------------------------------------- jobs nobody answered

    /** Every five minutes: finished jobs whose owner gave no answer for days are paid. */
    public static void tick(MinecraftServer server) {
        if (!PhoneServer.isRunning() || server.getTickCount() % 6000 != 100) return;
        long wait = waitMillis();
        PhoneServer.thenOnServer(PhoneServer.db().transaction(tx -> payUnanswered(tx, System.currentTimeMillis(), wait)), jobs -> {
            for (Job j : jobs) {
                SmartphoneMod.LOGGER.info("Smartphone: job {} paid automatically ({} to {})", j.id(), j.reward(), j.worker());
                for (UUID who : List.of(j.owner(), j.worker())) {
                    PhoneServer.notify(who, "jobs", Component.translatable("smartphone.jobs.notify.auto", j.reward()), Component.literal(j.title()), "job:" + j.id());
                }
            }
        });
    }

    static List<Job> payUnanswered(Connection tx, long now, long wait) throws SQLException {
        List<Long> due = new ArrayList<>();
        try (PreparedStatement ps = tx.prepareStatement("SELECT id FROM jobs WHERE status = 2 AND changed <= ?")) {
            ps.setLong(1, now - wait);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) due.add(rs.getLong(1));
            }
        }
        List<Job> paid = new ArrayList<>();
        for (long id : due) {
            Job j = job(tx, id);
            pay(tx, j, now);
            paid.add(j);
        }
        return paid;
    }
}
