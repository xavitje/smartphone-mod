package nl.smartphonemod.server;

import net.minecraft.core.BlockPos;

import java.nio.file.Files;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/** Self-check for the money in the Jobs app ({@code ./gradlew jobCheck}): balances plus held rewards must always add up. */
public final class JobCheck {
    private static final UUID ANNA = new UUID(0, 1), BO = new UUID(0, 2), CAS = new UUID(0, 3);
    private static final long DAY = 24L * 3600 * 1000, WAIT = 3 * DAY;

    public static void main(String[] args) throws Exception {
        PhoneDatabase db = PhoneDatabase.forTesting(Files.createTempDirectory("jobcheck").resolve("phone.db"));
        for (UUID u : new UUID[]{ANNA, BO, CAS}) db.upsertAccount(u, "P" + u.getLeastSignificantBits(), 100, true).get();
        db.transaction(c -> {
            long now = System.currentTimeMillis();
            // the normal way, with one "not done yet"
            is(null, post(c, ANNA, 30));
            balances(c, 70, 100, 100);
            no(c, ANNA, 1, JobService.TAKE, now);       // your own job
            no(c, BO, 1, JobService.FINISH, now);       // not taken
            no(c, BO, 1, JobService.PAY, now);          // only the owner pays
            yes(c, BO, 1, JobService.TAKE, now);
            no(c, CAS, 1, JobService.TAKE, now);        // too late
            no(c, CAS, 1, JobService.GIVE_UP, now);     // not yours
            no(c, ANNA, 1, JobService.CANCEL, now);     // someone is working on it
            yes(c, BO, 1, JobService.FINISH, now);
            no(c, ANNA, 1, JobService.CANCEL, now + 9 * DAY); // finished work can't be cancelled, however old
            yes(c, ANNA, 1, JobService.REJECT, now);
            yes(c, BO, 1, JobService.FINISH, now);
            no(c, BO, 1, JobService.PAY, now);          // the worker can't pay himself
            yes(c, ANNA, 1, JobService.PAY, now);
            no(c, ANNA, 1, JobService.PAY, now);        // never twice
            no(c, ANNA, 1, JobService.CANCEL, now);
            balances(c, 70, 130, 100);
            // too expensive, and too many
            is("smartphone.bank.error.insufficient", post(c, ANNA, 71));
            balances(c, 70, 130, 100);
            // cancelled while open; given up, then taken by someone else; taken back after days of nothing
            is(null, post(c, ANNA, 70));
            yes(c, ANNA, 2, JobService.CANCEL, now);
            no(c, ANNA, 2, JobService.CANCEL, now);
            no(c, BO, 2, JobService.TAKE, now);
            balances(c, 70, 130, 100);
            is(null, post(c, CAS, 40));
            yes(c, BO, 3, JobService.TAKE, now);
            yes(c, BO, 3, JobService.GIVE_UP, now);
            yes(c, ANNA, 3, JobService.TAKE, now);
            yes(c, CAS, 3, JobService.CANCEL, now + 4 * DAY);
            balances(c, 70, 130, 100);
            // no answer: paid automatically, once
            is(null, post(c, CAS, 25));
            yes(c, ANNA, 4, JobService.TAKE, now);
            is(0, JobService.payUnanswered(c, now + 9 * DAY, WAIT).size()); // taken, not finished
            yes(c, ANNA, 4, JobService.FINISH, now);
            is(0, JobService.payUnanswered(c, now + 2 * DAY, WAIT).size());
            is(1, JobService.payUnanswered(c, now + 4 * DAY, WAIT).size());
            is(0, JobService.payUnanswered(c, now + 9 * DAY, WAIT).size());
            balances(c, 95, 130, 75);
            // limits
            for (int i = 0; i < 5; i++) is(null, post(c, BO, 1));
            is("smartphone.jobs.error.too_many", post(c, BO, 1));
            for (int i = 5; i < 8; i++) yes(c, CAS, i, JobService.TAKE, now);
            no(c, CAS, 8, JobService.TAKE, now);
            return null;
        }).get();
        db.close();
        System.out.println("JobCheck OK");
    }

    private static String post(Connection c, UUID who, long reward) throws SQLException {
        return JobService.post(c, who, "job", "", reward, "", BlockPos.ZERO, 5);
    }

    private static void yes(Connection c, UUID who, long id, int action, long now) throws SQLException {
        is(true, JobService.step(c, who, false, id, action, now, WAIT).ok());
        total(c);
    }

    private static void no(Connection c, UUID who, long id, int action, long now) throws SQLException {
        is(false, JobService.step(c, who, false, id, action, now, WAIT).ok());
        total(c);
    }

    private static void total(Connection c) throws SQLException {
        is(300L, number(c, "SELECT (SELECT SUM(balance) FROM accounts) + (SELECT COALESCE(SUM(reward), 0) FROM jobs WHERE status < 3)"));
    }

    private static void balances(Connection c, long anna, long bo, long cas) throws SQLException {
        is(anna, PhoneDatabase.balanceSync(c, ANNA));
        is(bo, PhoneDatabase.balanceSync(c, BO));
        is(cas, PhoneDatabase.balanceSync(c, CAS));
    }

    private static long number(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static void is(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("expected " + expected + " but was " + actual);
    }
}
