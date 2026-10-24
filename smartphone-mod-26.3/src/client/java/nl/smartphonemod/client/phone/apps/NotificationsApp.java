package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.hud.Notifications;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.ui.UiKit;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Notification center (tap the clock in the status bar): earlier notifications; tap one to go there. */
public class NotificationsApp extends PhoneApp {
    @Override
    public String id() {
        return "notifications";
    }

    @Override
    protected boolean wallpaper() {
        return true;
    }

    static Component ago(long time) {
        long s = Math.max(0, (System.currentTimeMillis() - time) / 1000);
        if (s < 60) return Component.translatable("smartphone.notify.center.now");
        if (s < 3600) return Component.translatable("smartphone.notify.center.minutes", s / 60);
        return Component.translatable("smartphone.notify.center.hours", s / 3600);
    }

    @Override
    protected void build(LinearLayout col) {
        UiKit.Button clear = Notifications.HISTORY.isEmpty() ? null
                : new UiKit.Button(40, 14, Component.translatable("smartphone.notify.center.clear"), UiKit.Style.TINTED, UiKit.WHITE, () -> {
                    Notifications.HISTORY.clear();
                    phone.refresh();
                });
        header(col, Component.translatable("smartphone.notify.center.title"), clear);
        UiKit.ScrollList list = list("notes", 3, true);
        col.addChild(list);
        List<UiKit.Row> rows = new ArrayList<>();
        if (Notifications.HISTORY.isEmpty()) rows.add(UiKit.textRow(Component.translatable("smartphone.notify.center.empty"), 0xD8FFFFFF));
        for (Notifications.Note n : Notifications.HISTORY) {
            UiKit.ListRow.Leading icon = (g, x, y, size) ->
                    g.blit(RenderPipelines.GUI_TEXTURED, Notifications.icon(n.app()), x, y, 0, 0, size, size, 64, 64, 64, 64);
            rows.add(new UiKit.ListRow(icon, n.title(), n.body(), ago(n.time()), UiKit.TEXT_2, () -> {
                PhoneApp target = n.link() != null ? n.link().get() : HomeApp.create(n.app());
                if (target != null) phone.replace(target);
            }));
        }
        list.rows(rows);
    }
}
