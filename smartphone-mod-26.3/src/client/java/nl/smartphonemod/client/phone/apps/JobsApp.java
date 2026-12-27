package nl.smartphonemod.client.phone.apps;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;
import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import nl.smartphonemod.server.JobService;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Jobs: offer a reward for a job, or earn one. The reward is held by the bank until the job is done. */
public class JobsApp extends PhoneApp {
    /** 0 = open jobs, 1 = yours (kept while the game runs; posting a job goes to 1). */
    private static int tab;
    private boolean requested;

    @Override
    public String id() {
        return "jobs";
    }

    private static void request() {
        ClientPlayNetworking.send(C2S.JobList.INSTANCE);
    }

    @Override
    protected void build(LinearLayout col) {
        header(col, Component.translatable("smartphone.app.jobs"), new UiKit.Button(46, 16, Component.translatable("smartphone.jobs.add"),
                UiKit.Style.FILLED, UiKit.BLUE, () -> phone.open(new NewJob())));
        if (!requested) {
            requested = true;
            request();
        }
        S2C.JobData data = ClientPhoneState.jobs;
        List<S2C.JobEntry> all = data == null ? List.of() : data.jobs();
        long waiting = all.stream().filter(JobsApp::needsYou).count();
        col.addChild(new UiKit.Segmented(w, List.of(Component.translatable("smartphone.jobs.tab.open"),
                Component.translatable("smartphone.jobs.tab.mine").append(waiting > 0 ? " (" + waiting + ")" : "")), tab, i -> {
            tab = i;
            phone.refresh();
        }));
        if (data != null) status(col, data.statusKey(), data.statusArg(), data.ok(), ClientPhoneState.jobsTime);
        UiKit.ScrollList list = list("jobs" + tab, 3, true);
        col.addChild(list);
        List<UiKit.Row> rows = new ArrayList<>();
        if (data == null) {
            rows.add(UiKit.textRow(Component.translatable("smartphone.loading"), UiKit.TEXT_3));
        } else if (tab == 0) {
            section(rows, null, all.stream().filter(j -> j.status() == JobService.OPEN && !j.mine()).toList());
            if (rows.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.jobs.empty"), UiKit.TEXT_3));
            if (data.admin()) section(rows, "smartphone.jobs.section.admin", all.stream()
                    .filter(j -> j.status() != JobService.OPEN && j.status() < JobService.PAID && !j.mine() && !j.working()).toList());
        } else {
            section(rows, "smartphone.jobs.section.doing", all.stream().filter(j -> j.working() && j.status() < JobService.PAID).toList());
            section(rows, "smartphone.jobs.section.posted", all.stream().filter(j -> j.mine() && j.status() < JobService.PAID).toList());
            section(rows, "smartphone.jobs.section.done", all.stream().filter(j -> (j.mine() || j.working()) && j.status() >= JobService.PAID).toList());
            if (rows.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.jobs.none_mine"), UiKit.TEXT_3));
        }
        list.rows(rows);
    }

    /** The other player waits for something only you can do. */
    private static boolean needsYou(S2C.JobEntry j) {
        return j.mine() && j.status() == JobService.REVIEW;
    }

    private void section(List<UiKit.Row> rows, String title, List<S2C.JobEntry> jobs) {
        if (jobs.isEmpty()) return;
        if (title != null) rows.add(UiKit.headerRow(Component.translatable(title)));
        for (S2C.JobEntry j : jobs) {
            Component sub = j.status() == JobService.OPEN && !j.mine() ? Component.translatable("smartphone.jobs.by", j.owner()) : state(j);
            rows.add(new UiKit.ListRow(dot(j), Component.literal(j.title()), sub, Component.literal(j.reward() + " ◆"),
                    j.status() == JobService.CANCELLED ? UiKit.TEXT_3 : UiKit.GREEN, () -> phone.open(new Detail(j.id()))));
        }
    }

    private static int color(S2C.JobEntry j) {
        return switch (j.status()) {
            case JobService.OPEN -> UiKit.BLUE;
            case JobService.TAKEN -> UiKit.ORANGE;
            case JobService.REVIEW, JobService.PAID -> UiKit.GREEN;
            default -> UiKit.TEXT_3;
        };
    }

    private static Component state(S2C.JobEntry j) {
        return switch (j.status()) {
            case JobService.OPEN -> Component.translatable("smartphone.jobs.state.open");
            case JobService.TAKEN -> Component.translatable("smartphone.jobs.state.taken", j.worker());
            case JobService.REVIEW -> Component.translatable(j.mine() ? "smartphone.jobs.state.review_you" : "smartphone.jobs.state.review", j.owner());
            case JobService.PAID -> Component.translatable("smartphone.jobs.state.paid", j.worker());
            default -> Component.translatable("smartphone.jobs.state.cancelled");
        };
    }

    /** The other player's avatar on a ring in the colour of the state. */
    private static UiKit.ListRow.Leading dot(S2C.JobEntry j) {
        String who = j.mine() && !j.worker().isEmpty() ? j.worker() : j.owner();
        return (g, x, y, size) -> {
            UiKit.circle(g, x + size / 2, y + size / 2, size / 2, color(j));
            UiKit.avatar(g, x + 2, y + 2, size - 4, who, false);
        };
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update == PhoneScreen.Update.JOBS) phone.refresh();
    }

    // ------------------------------------------------------------------ one job

    /** Everything about one job, with the buttons for what you can do now. */
    public static class Detail extends PhoneApp {
        private final long job;
        private boolean requested;
        private int confirm = -1;

        public Detail(long job) {
            this.job = job;
        }

        @Override
        public String id() {
            return "jobs";
        }

        @Override
        public Supplier<PhoneApp> reopener() {
            return () -> new Detail(job);
        }

        @Override
        protected void build(LinearLayout col) {
            if (!requested) {
                requested = true;
                request();
            }
            S2C.JobData data = ClientPhoneState.jobs;
            S2C.JobEntry j = data == null ? null : data.jobs().stream().filter(e -> e.id() == job).findFirst().orElse(null);
            if (j == null) {
                header(col, Component.translatable("smartphone.app.jobs"), null);
                if (data != null) status(col, data.statusKey(), data.statusArg(), data.ok(), ClientPhoneState.jobsTime);
                col.addChild(new UiKit.Label(Component.translatable(data == null ? "smartphone.loading" : "smartphone.jobs.error.gone"), UiKit.TEXT_2, w));
                return;
            }
            header(col, Component.literal(j.title()), null);
            col.addChild(new UiKit.Label(Component.literal(j.reward() + " ◆"), UiKit.GREEN, w).scale(1.6f), s -> s.paddingBottom(2));
            col.addChild(new UiKit.Label(state(j), color(j), w));
            if (!j.mine()) col.addChild(new UiKit.Label(Component.translatable("smartphone.jobs.by", j.owner()), UiKit.TEXT_2, w));
            if (!j.body().isEmpty()) col.addChild(new UiKit.Label(Component.literal(j.body()), UiKit.TEXT, w), s -> s.paddingTop(4).paddingBottom(4));
            if (!j.dimension().isEmpty() && j.status() < JobService.PAID) place(col, j);

            if (j.status() == JobService.OPEN && !j.mine()) {
                button(col, "take", JobService.TAKE, UiKit.Style.FILLED, UiKit.BLUE, false);
                col.addChild(new UiKit.Label(Component.translatable("smartphone.jobs.hint.take"), UiKit.TEXT_2, w));
            }
            if (j.working() && j.status() == JobService.TAKEN) button(col, "finish", JobService.FINISH, UiKit.Style.FILLED, UiKit.GREEN, false);
            if (j.working() && j.status() == JobService.REVIEW) hint(col, "smartphone.jobs.hint.auto_worker", data);
            if (j.working() && j.status() < JobService.PAID) button(col, "give_up", JobService.GIVE_UP, UiKit.Style.TINTED, UiKit.RED, true);

            boolean busy = j.status() == JobService.TAKEN || j.status() == JobService.REVIEW;
            if (busy && (j.mine() || data.admin() && !j.working())) button(col, "pay", JobService.PAY, UiKit.Style.FILLED, UiKit.GREEN, true);
            if (j.mine() && j.status() == JobService.REVIEW) {
                button(col, "reject", JobService.REJECT, UiKit.Style.TINTED, UiKit.ORANGE, false);
                hint(col, "smartphone.jobs.hint.auto_owner", data);
            }
            boolean old = System.currentTimeMillis() - j.changed() > data.answerDays() * 24L * 3600 * 1000;
            if (j.status() == JobService.OPEN && (j.mine() || data.admin()) || busy && data.admin() || j.mine() && j.status() == JobService.TAKEN && old) {
                button(col, "cancel", JobService.CANCEL, UiKit.Style.TINTED, UiKit.RED, true);
            } else if (j.mine() && j.status() == JobService.TAKEN) {
                hint(col, "smartphone.jobs.hint.cancel_later", data);
            }
            status(col, data.statusKey(), data.statusArg(), data.ok(), ClientPhoneState.jobsTime);
        }

        private void hint(LinearLayout col, String key, S2C.JobData data) {
            col.addChild(new UiKit.Label(Component.translatable(key, data.answerDays()), UiKit.TEXT_2, w));
        }

        private void place(LinearLayout col, S2C.JobEntry j) {
            var p = j.pos();
            var t = ClientPhoneState.adhocTarget;
            boolean nav = ClientPhoneState.navigationTarget == -1 && t != null && t.x() == p.getX() && t.z() == p.getZ();
            col.addChild(new UiKit.Button(w, 18, Component.literal("📍 " + p.getX() + ", " + p.getY() + ", " + p.getZ() + "  ")
                    .append(Component.translatable(nav ? "smartphone.messages.card.navigating" : "smartphone.messages.card.navigate")),
                    UiKit.Style.GREY, UiKit.BLUE, () -> {
                ClientPhoneState.adhocTarget = new S2C.WaypointEntry(-1, j.title(), j.dimension(), p.getX(), p.getY(), p.getZ());
                ClientPhoneState.navigationTarget = -1;
                phone.refresh();
            }));
        }

        /** {@code sure}: asks once more before it does something with the money or the other player's work. */
        private void button(LinearLayout col, String key, int action, UiKit.Style style, int color, boolean sure) {
            boolean asking = confirm == action;
            col.addChild(new UiKit.Button(w, 18, Component.translatable("smartphone.jobs.do." + key + (asking ? ".sure" : "")),
                    asking ? UiKit.Style.FILLED : style, color, () -> {
                if (sure && !asking) {
                    confirm = action;
                    phone.refresh();
                    return;
                }
                confirm = -1;
                ClientPlayNetworking.send(new C2S.JobAction(job, action));
            }));
        }

        @Override
        protected void onUpdate(PhoneScreen.Update update) {
            if (update == PhoneScreen.Update.JOBS) phone.refresh();
        }
    }

    // ------------------------------------------------------------------ a new job

    public static class NewJob extends PhoneApp {
        private boolean here;

        @Override
        public String id() {
            return "jobs";
        }

        @Override
        protected void build(LinearLayout col) {
            header(col, Component.translatable("smartphone.jobs.new"), null);
            col.addChild(field("title", w, Component.translatable("smartphone.jobs.title"), JobService.MAX_TITLE, this::post));
            col.addChild(field("body", w, Component.translatable("smartphone.jobs.body"), JobService.MAX_BODY, this::post));
            col.addChild(numberField("reward", w, Component.translatable("smartphone.jobs.reward"), 9, this::post));
            col.addChild(new UiKit.ToggleRow(w, Component.translatable("smartphone.jobs.here"), here, () -> {
                here = !here;
                phone.refresh();
            }));
            col.addChild(new UiKit.Button(w, 18, Component.translatable("smartphone.jobs.post"), UiKit.Style.FILLED, UiKit.BLUE, this::post));
            col.addChild(new UiKit.Label(Component.translatable("smartphone.jobs.hint.hold", ClientPhoneState.balance), UiKit.TEXT_2, w));
            S2C.JobData d = ClientPhoneState.jobs;
            if (d != null && !d.ok()) status(col, d.statusKey(), d.statusArg(), false, ClientPhoneState.jobsTime);
        }

        private void post() {
            if (text("title").isEmpty() || number("reward") <= 0) {
                ClientPhoneState.jobsError("smartphone.jobs.error.form");
                phone.refresh();
                return;
            }
            ClientPlayNetworking.send(new C2S.JobCreate(text("title"), text("body"), number("reward"), here));
        }

        @Override
        protected void onUpdate(PhoneScreen.Update update) {
            if (update != PhoneScreen.Update.JOBS) return;
            if (ClientPhoneState.jobs.ok() && ClientPhoneState.jobs.statusKey().equals("smartphone.jobs.posted")) {
                tab = 1;
                phone.back();
            }
            else phone.refresh();
        }
    }
}
