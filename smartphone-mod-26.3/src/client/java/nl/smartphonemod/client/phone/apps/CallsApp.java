package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.call.CallClient;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Calls: recent calls and everyone you can call (online players first), each with a video call button. */
public class CallsApp extends PhoneApp {
    private boolean requested;
    private int tab; // 0 = recent, 1 = contacts

    @Override
    public String id() {
        return "calls";
    }

    @Override
    protected void build(LinearLayout col) {
        header(col, Component.translatable("smartphone.app.calls"), null);
        if (!requested) {
            requested = true;
            ClientPlayNetworking.send(C2S.ContactsRequest.INSTANCE);
            ClientPlayNetworking.send(C2S.CallLogRequest.INSTANCE);
        }
        col.addChild(new UiKit.Segmented(w, List.of(Component.translatable("smartphone.calls.recent"),
                Component.translatable("smartphone.calls.contacts")), tab, i -> {
            tab = i;
            phone.refresh();
        }), s -> s.paddingBottom(4));
        if (tab == 1) {
            col.addChild(field("search", w, Component.translatable("smartphone.messages.search"), 16, this::callFirstMatch)
                    .suggestPlayers(this::callByName), s -> s.paddingBottom(2));
        }
        UiKit.ScrollList list = list(tab == 0 ? "recent" : "contacts", 3, true);
        col.addChild(list);
        list.rows(tab == 0 ? recentRows() : contactRows());
    }

    private boolean online(UUID uuid) {
        if (ClientPhoneState.contacts != null)
            for (S2C.ContactEntry c : ClientPhoneState.contacts) if (c.uuid().equals(uuid)) return c.online();
        return mc.getConnection() != null && mc.getConnection().getPlayerInfo(uuid) != null;
    }

    private List<UiKit.Row> recentRows() {
        List<UiKit.Row> rows = new ArrayList<>();
        if (CallClient.log.isEmpty()) {
            rows.add(UiKit.textRow(Component.translatable("smartphone.calls.none"), UiKit.TEXT_2));
            rows.add(UiKit.textRow(Component.translatable("smartphone.calls.none_hint"), UiKit.TEXT_3));
            return rows;
        }
        for (S2C.CallEntry e : CallClient.log) {
            boolean missed = !e.outgoing() && e.status() == 1;
            String kind = switch (e.status()) {
                case 0 -> e.outgoing() ? "smartphone.calls.outgoing" : "smartphone.calls.incoming";
                case 1 -> e.outgoing() ? "smartphone.calls.no_answer" : "smartphone.calls.missed";
                case 2 -> e.outgoing() ? "smartphone.calls.declined_by" : "smartphone.calls.declined";
                default -> "smartphone.calls.not_reached";
            };
            String type = Component.translatable(e.video() ? "smartphone.calls.kind_video" : "smartphone.calls.kind_voice").getString();
            Component sub = e.status() == 0
                    ? Component.literal((e.outgoing() ? "↗ " : "↙ ") + type + " · " + time(e.seconds()) + " · " + ago(e.time()))
                    : Component.translatable(kind).append(" · " + type + " · " + ago(e.time()));
            boolean on = online(e.peer());
            // tap a recent call to call back the same way (sound only or video)
            rows.add(new UiKit.ListRow(UiKit.avatarOf(e.name(), false),
                    Component.literal(e.name()).withColor(missed ? UiKit.RED : UiKit.TEXT), sub,
                    on ? Component.literal("●") : null, UiKit.GREEN, on ? () -> call(e.peer(), e.name(), e.video()) : null));
        }
        return rows;
    }

    private List<UiKit.Row> contactRows() {
        List<UiKit.Row> rows = new ArrayList<>();
        var contacts = ClientPhoneState.contacts;
        if (contacts == null) {
            rows.add(UiKit.textRow(Component.translatable("smartphone.loading"), UiKit.TEXT_2));
            return rows;
        }
        List<S2C.ContactEntry> sorted = new ArrayList<>(contacts);
        sorted.sort(java.util.Comparator.comparing((S2C.ContactEntry c) -> !c.online()).thenComparing(c -> c.name().toLowerCase(java.util.Locale.ROOT)));
        for (S2C.ContactEntry c : sorted) {
            UiKit.ListRow row = new UiKit.ListRow(UiKit.avatarOf(c.name(), false), Component.literal(c.name()),
                    Component.translatable(c.online() ? "smartphone.messages.online" : "smartphone.messages.offline"), null, 0, null);
            if (c.online()) callButtons(row, c.uuid(), c.name());
            rows.add(row);
        }
        if (sorted.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.messages.empty"), UiKit.TEXT_2));
        return rows;
    }

    /** "Call" (a normal call: sound and your face) and "Video". */
    private void callButtons(UiKit.ListRow row, UUID uuid, String name) {
        row.button(Component.translatable("smartphone.calls.call"), UiKit.GREEN, () -> call(uuid, name, false));
        row.button(Component.translatable("smartphone.calls.video"), UiKit.BLUE, () -> call(uuid, name, true));
    }

    private void call(UUID uuid, String name, boolean video) {
        if (CallClient.inCall()) {
            phone.showCall();
            return;
        }
        CallClient.call(uuid, name, video);
    }

    private void callByName(String name) {
        for (var e : nl.smartphonemod.client.PlayerNames.search(name, 50)) {
            if (e.name().equalsIgnoreCase(name)) {
                fields.remove("search");
                call(e.uuid(), e.name(), false);
                return;
            }
        }
    }

    private void callFirstMatch() {
        var matches = nl.smartphonemod.client.PlayerNames.search(text("search"), 1);
        if (!matches.isEmpty()) callByName(matches.get(0).name());
    }

    private static String time(int seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private static String ago(long t) {
        long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
        if (s < 60) return Component.translatable("smartphone.board.ago.now").getString();
        if (s < 3600) return Component.translatable("smartphone.board.ago.min", s / 60).getString();
        if (s < 86400) return Component.translatable("smartphone.board.ago.hour", s / 3600).getString();
        return Component.translatable("smartphone.board.ago.day", s / 86400).getString();
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update == PhoneScreen.Update.CALL) {
            if (CallClient.inCall()) phone.showCall();
            else phone.refresh();
        } else if (update == PhoneScreen.Update.CONTACTS) {
            phone.refresh();
        }
    }
}
