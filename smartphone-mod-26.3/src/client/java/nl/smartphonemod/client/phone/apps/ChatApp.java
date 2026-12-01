package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.PhotoCache;
import nl.smartphonemod.client.phone.PhoneApp;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.Conv;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** One conversation, direct or group. Photos show inline and open full-size when tapped. */
public class ChatApp extends PhoneApp {
    private final Conv conv;
    private final String title;
    private boolean requested;
    private boolean scrollToBottom = true;
    private boolean attachOpen;
    private long lastTypingSent;
    private boolean typingShown;

    @Override
    public java.util.function.Supplier<PhoneApp> reopener() {
        Conv c = conv;
        String t = title;
        return () -> new ChatApp(c, t);
    }

    public ChatApp(Conv conv, String title) {
        this.conv = conv;
        this.title = title;
    }

    public Conv conv() {
        return conv;
    }

    @Override
    public String id() {
        return "messages";
    }

    @Override
    protected void build(LinearLayout col) {
        S2C.ChatThread thread = ClientPhoneState.thread != null && ClientPhoneState.thread.conv().equals(conv)
                ? ClientPhoneState.thread : ClientPhoneState.threads.get(conv); // cached copy until the fresh one arrives
        UiKit.Button info = conv.isGroup()
                ? new UiKit.Button(34, 14, Component.translatable("smartphone.messages.info"), UiKit.Style.TINTED, UiKit.BLUE,
                () -> phone.open(new GroupInfoApp(conv.group(), thread == null ? title : thread.title())))
                : null;
        header(col, Component.literal(thread == null ? title : thread.title()), info);
        Component subtitle;
        if (thread == null) subtitle = Component.translatable("smartphone.loading");
        else if (conv.isGroup()) subtitle = Component.literal(String.join(", ", thread.members()));
        else subtitle = Component.translatable(thread.online() ? "smartphone.messages.online" : "smartphone.messages.offline");
        String typist = typist();
        if (typist != null) subtitle = conv.isGroup() ? Component.translatable("smartphone.messages.typing_name", typist)
                : Component.translatable("smartphone.messages.typing");
        col.addChild(new UiKit.Label(Component.literal(UiKit.ellipsize(subtitle.getString(), w)), UiKit.TEXT_2, w));

        if (!requested) {
            requested = true;
            ClientPlayNetworking.send(new C2S.OpenThread(conv));
            ClientPlayNetworking.send(C2S.BankRequest.INSTANCE); // to show whether payment requests are still open
        }

        UiKit.ScrollList list = list("thread", 3, true);
        col.addChild(list);
        List<UiKit.Row> rows = new ArrayList<>();
        if (thread != null) {
            if (thread.messages().isEmpty()) {
                rows.add(UiKit.textRow(Component.translatable("smartphone.messages.say_hi", thread.title()), UiKit.TEXT_2));
            }
            if (!conv.isGroup() && !thread.online()) {
                rows.add(UiKit.textRow(Component.translatable("smartphone.messages.offline_hint"), UiKit.TEXT_3));
            }
            SimpleDateFormat time = new SimpleDateFormat("dd-MM HH:mm");
            String lastSender = "";
            int lastMine = -1;
            for (int i = 0; i < thread.messages().size(); i++) if (thread.messages().get(i).mine()) lastMine = i;
            for (int i = 0; i < thread.messages().size(); i++) {
                S2C.MessageEntry m = thread.messages().get(i);
                boolean showName = conv.isGroup() && !m.mine() && !m.sender().equals(lastSender);
                lastSender = m.mine() ? "" : m.sender();
                Component when = Component.literal(time.format(new Date(m.timestamp())))
                        .append(Component.literal("  ·  ")).append(Component.translatable("smartphone.messages.options_hint").withColor(UiKit.TEXT_3));
                UiKit.Row row;
                if (m.kind() == S2C.MessageEntry.PAY_REQUEST) row = ChatCards.payRequest(this, m, showName, w);
                else if (m.kind() == S2C.MessageEntry.LOCATION) row = ChatCards.location(this, m, showName);
                else if (m.kind() == S2C.MessageEntry.VIDEO) row = ChatCards.video(this, m, showName);
                else row = bubble(m, showName, when);
                rows.add(selectable(row, m));
                if (m.id() == selected) rows.add(actions(m));
                if (i == lastMine && !conv.isGroup()) rows.add(ChatCards.meta(m.read()
                        ? Component.translatable("smartphone.messages.read") : Component.translatable("smartphone.messages.delivered")));
            }
            if (typist() != null) rows.add(ChatCards.typing());
        }
        typingShown = typist() != null;
        list.rows(rows);
        if (scrollToBottom) {
            phone.afterLayout(list::scrollToBottom);
            scrollToBottom = false;
        }
    }

    /** Name of whoever is typing in this conversation right now, or null. */
    private String typist() {
        var e = ClientPhoneState.typing.get(conv);
        return e != null && e.getValue() > System.currentTimeMillis() ? e.getKey() : null;
    }

    void refreshPhone() {
        phone.refresh();
    }

    void openApp(PhoneApp app) {
        phone.open(app);
    }

    @Override
    protected void tick() {
        String t = text("msg");
        long now = System.currentTimeMillis();
        if (!t.isEmpty() && now - lastTypingSent > 2500) {
            lastTypingSent = now;
            ClientPlayNetworking.send(new C2S.Typing(conv));
        }
        if (typingShown && typist() == null) phone.refresh(); // the "typing…" ran out
    }

    @Override
    protected void buildBottom(LinearLayout bottom) {
        if (attachOpen) {
            // Photo and video on the first row; location (and a payment request in a direct chat) on the second.
            int bw = (w - 3) / 2;
            LinearLayout media = LinearLayout.horizontal().spacing(3);
            media.addChild(new UiKit.Button(bw, 16, Component.translatable("smartphone.messages.attach.photo"), UiKit.Style.TINTED, UiKit.BLUE, () -> {
                attachOpen = false;
                phone.open(new PhotosApp(id -> ClientPlayNetworking.send(new C2S.SendMessage(conv, "", id))));
            }));
            media.addChild(new UiKit.Button(bw, 16, Component.translatable("smartphone.messages.attach.video"), UiKit.Style.TINTED, 0xFFFF375F, () -> {
                attachOpen = false;
                phone.open(PhotosApp.pickVideo(id -> ClientPlayNetworking.send(new C2S.ShareVideo(conv, id))));
            }));
            bottom.addChild(media);
            LinearLayout other = LinearLayout.horizontal().spacing(3);
            int ow = conv.isGroup() ? w : bw;
            other.addChild(new UiKit.Button(ow, 16, Component.translatable("smartphone.messages.attach.location"), UiKit.Style.TINTED, UiKit.GREEN, () -> {
                attachOpen = false;
                ClientPlayNetworking.send(new C2S.ShareLocation(conv));
                scrollToBottom = true;
                phone.refresh();
            }));
            if (!conv.isGroup()) {
                other.addChild(new UiKit.Button(bw, 16, Component.translatable("smartphone.messages.attach.request"), UiKit.Style.TINTED, UiKit.ORANGE, () -> {
                    attachOpen = false;
                    BankApp bank = new BankApp(1);
                    bank.prefill("req_from", title);
                    phone.open(bank);
                }));
            }
            bottom.addChild(other);
        }
        LinearLayout input = LinearLayout.horizontal().spacing(3);
        input.addChild(new UiKit.Button(18, 18, Component.literal(attachOpen ? "×" : "+"), UiKit.Style.GREY, UiKit.BLUE, () -> {
            attachOpen = !attachOpen;
            phone.refresh();
        }));
        input.addChild(field("msg", w - 18 - 22 - 6, Component.translatable("smartphone.messages.placeholder"),
                ClientPhoneState.serverInfo.maxMessageLength(), this::send));
        input.addChild(new UiKit.Button(22, 18, Component.literal("↑"), UiKit.Style.FILLED, UiKit.BLUE, this::send).radius(9));
        bottom.addChild(input);
        if (focusKey == null) focusKey = "msg";
    }

    private void send() {
        String text = text("msg");
        if (text.isEmpty()) return;
        ClientPlayNetworking.send(new C2S.SendMessage(conv, text, 0));
        fields.put("msg", "");
        focusKey = "msg";
        scrollToBottom = true;
        phone.refresh();
    }

    @Override
    protected void onUpdate(PhoneScreen.Update update) {
        if (update == PhoneScreen.Update.THREAD) {
            scrollToBottom = true;
            phone.refresh();
        } else if (update == PhoneScreen.Update.THREAD_TYPING) {
            if (typist() != null && !typingShown) scrollToBottom = true;
            phone.refresh();
        } else if (update == PhoneScreen.Update.BANK || update == PhoneScreen.Update.PHOTO) {
            phone.refresh();
        }
    }

    /** The message whose options (delete) are shown, or -1. */
    private long selected = -1;

    private void select(S2C.MessageEntry m) {
        selected = selected == m.id() ? -1 : m.id();
        phone.refresh();
    }

    /** Right-click on any message shows its options; the selected one is lightly highlighted. */
    private UiKit.Row selectable(UiKit.Row inner, S2C.MessageEntry m) {
        return new UiKit.Row() {
            public int height(int width) { return inner.height(width); }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                if (m.id() == selected) UiKit.roundRect(g, x - 1, y - 1, width + 2, inner.height(width) + 2, 6, 0x22FFFFFF);
                inner.draw(g, x, y, width, hovered, mx, my);
            }

            public boolean clickable() { return inner.clickable(); }

            public void click(int mx, int my, int width) { inner.click(mx, my, width); }

            public boolean rightClick(int mx, int my, int width) {
                select(m);
                return true;
            }

            public Component tooltip() { return inner.tooltip(); }
        };
    }

    /** Options under a selected message: delete for me, delete for everyone (own messages), cancel. */
    private UiKit.Row actions(S2C.MessageEntry m) {
        List<Component> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add(Component.translatable("smartphone.messages.delete_me"));
        acts.add(() -> delete(m, false));
        if (m.mine() && m.kind() != S2C.MessageEntry.PAY_REQUEST && m.kind() != S2C.MessageEntry.DELETED) {
            labels.add(Component.translatable("smartphone.messages.delete_all"));
            acts.add(() -> delete(m, true));
        }
        labels.add(Component.literal("×"));
        acts.add(() -> { selected = -1; phone.refresh(); });
        int[][] boxes = new int[labels.size()][];
        return new UiKit.Row() {
            public int height(int width) { return 16; }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                // small text (0.8) so all options fit next to each other
                float s = 0.8f;
                int[] ws = new int[labels.size()];
                int total = -4;
                for (int i = 0; i < ws.length; i++) {
                    ws[i] = (int) Math.ceil(font.width(labels.get(i)) * s) + 10;
                    total += ws[i] + 4;
                }
                if (total > width) { // still too wide: share the room
                    int each = (width - 4 * (ws.length - 1)) / ws.length;
                    total = -4;
                    for (int i = 0; i < ws.length; i++) { ws[i] = Math.min(ws[i], each); total += ws[i] + 4; }
                }
                int bx = m.mine() ? x + width - total : x;
                for (int i = 0; i < labels.size(); i++) {
                    int bw = ws[i];
                    boolean over = mx >= bx - x && mx < bx - x + bw && my >= 1 && my < 15;
                    boolean danger = i < labels.size() - 1;
                    UiKit.roundRect(g, bx, y + 1, bw, 14, 7, over ? (danger ? 0xFFB3261E : UiKit.SURFACE_3) : (danger ? 0xFF8C1D18 : UiKit.SURFACE_2));
                    g.pose().pushMatrix();
                    g.pose().translate(bx + 5, y + 4.5f);
                    g.pose().scale(s, s);
                    g.text(font, UiKit.ellipsize(labels.get(i).getString(), (int) ((bw - 10) / s)), 0, 0, UiKit.WHITE, false);
                    g.pose().popMatrix();
                    boxes[i] = new int[]{bx - x, bw};
                    bx += bw + 4;
                }
            }

            public boolean clickable() { return true; }

            public void click(int mx, int my, int width) {
                for (int i = 0; i < boxes.length; i++)
                    if (boxes[i] != null && mx >= boxes[i][0] && mx < boxes[i][0] + boxes[i][1]) { acts.get(i).run(); return; }
            }
        };
    }

    private void delete(S2C.MessageEntry m, boolean everyone) {
        ClientPlayNetworking.send(new C2S.MessageDelete(m.id(), everyone));
        selected = -1;
        phone.refresh();
    }

    /** Chat bubble (text or photo). Own messages are blue and right-aligned. */
    private UiKit.Row bubble(S2C.MessageEntry m, boolean showName, Component tooltip) {
        boolean deleted = m.kind() == S2C.MessageEntry.DELETED;
        Component text = deleted ? Component.translatable("smartphone.messages.deleted").withStyle(s -> s.withItalic(true))
                : Component.literal(m.body());
        return new UiKit.Row() {
            private List<FormattedCharSequence> lines(int width) {
                return m.body().isEmpty() && !deleted ? List.of() : font.split(text, (int) (width * 0.72) - 12);
            }

            private int photoW(int width) {
                return (int) (width * 0.62);
            }

            private int photoH(int width) {
                PhotoCache.Photo p = PhotoCache.get(m.photoId());
                int pw = photoW(width);
                return p == null ? pw * 9 / 16 : Math.min(pw * 4 / 3, pw * p.height() / Math.max(1, p.width()));
            }

            public int height(int width) {
                int h = (showName ? 10 : 0);
                if (m.photoId() > 0) h += photoH(width) + (m.body().isEmpty() ? 0 : 2);
                if (!m.body().isEmpty() || deleted) h += lines(width).size() * 10 + 6;
                return h;
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                if (showName) {
                    g.pose().pushMatrix();
                    g.pose().translate(x + 6, y + 1);
                    g.pose().scale(0.8f, 0.8f);
                    g.text(font, m.sender(), 0, 0, UiKit.avatarColor(m.sender()), false);
                    g.pose().popMatrix();
                    y += 10;
                }
                if (m.photoId() > 0) {
                    int pw = photoW(width), ph = photoH(width);
                    int px = m.mine() ? x + width - pw : x;
                    PhotoCache.Photo p = PhotoCache.get(m.photoId());
                    if (p != null) {
                        g.blit(RenderPipelines.GUI_TEXTURED, p.texture(), px, y, 0, 0, pw, ph, p.width(), p.height(), p.width(), p.height());
                        UiKit.cornerMask(g, px, y, pw, ph, 6, UiKit.BG);
                    } else {
                        UiKit.roundRect(g, px, y, pw, ph, 6, UiKit.SURFACE_2);
                        UiKit.textCentered(g, Component.translatable("smartphone.photos.loading"), px + pw / 2, y + ph / 2 - 4, UiKit.TEXT_3);
                    }
                    y += ph + 2;
                }
                List<FormattedCharSequence> ls = lines(width);
                if (ls.isEmpty()) return;
                int tw = 0;
                for (FormattedCharSequence l : ls) tw = Math.max(tw, font.width(l));
                int bw = tw + 12, bh = ls.size() * 10 + 6;
                int bx = m.mine() ? x + width - bw : x;
                UiKit.roundRect(g, bx, y, bw, bh, 8, deleted ? UiKit.SURFACE : m.mine() ? UiKit.BLUE : UiKit.SURFACE_2);
                int ty = y + 4;
                for (FormattedCharSequence l : ls) {
                    g.text(font, l, bx + 6, ty, deleted ? UiKit.TEXT_3 : m.mine() ? UiKit.WHITE : UiKit.TEXT, false);
                    ty += 10;
                }
            }

            public boolean clickable() {
                return true;
            }

            public void click(int mx, int my, int width) {
                if (m.photoId() > 0 && my < photoH(width) + (showName ? 10 : 0)) phone.open(new PhotoViewerApp(m.photoId(), m.mine()));
                else select(m); // tapping a text bubble shows its options too
            }

            public Component tooltip() {
                return tooltip;
            }
        };
    }
}
