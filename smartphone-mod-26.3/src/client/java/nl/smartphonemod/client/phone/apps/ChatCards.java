package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Special rows in a chat: payment request cards, shared locations, "read" and "typing…". */
final class ChatCards {
    private ChatCards() {}

    private static ItemStack diamond;

    private static void name(GuiGraphicsExtractor g, String sender, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x + 6, y + 1);
        g.pose().scale(0.8f, 0.8f);
        g.text(UiKit.font(), sender, 0, 0, UiKit.avatarColor(sender), false);
        g.pose().popMatrix();
    }

    private static void small(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.75f, 0.75f);
        g.text(UiKit.font(), s, 0, 0, color, false);
        g.pose().popMatrix();
    }

    // ------------------------------------------------------------------ payment request

    static UiKit.Row payRequest(ChatApp chat, S2C.MessageEntry m, boolean showName, int listWidth) {
        String[] parts = m.data().split("\\|", 3);
        long id = parts.length > 0 ? parse(parts[0]) : 0, amount = parts.length > 1 ? parse(parts[1]) : 0;
        String memo = parts.length > 2 ? parts[2] : "";
        return new UiKit.Row() {
            private S2C.RequestEntry open() {
                return ClientPhoneState.requests.stream().filter(r -> r.id() == id).findFirst().orElse(null);
            }

            private boolean canPay() {
                S2C.RequestEntry r = open();
                return r != null && r.incoming() && !m.mine();
            }

            public int height(int width) {
                return (showName ? 10 : 0) + 50;
            }

            private int cardW(int width) {
                return (int) (width * 0.8);
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                if (showName) {
                    name(g, m.sender(), x, y);
                    y += 10;
                }
                int cw = cardW(width), cx = m.mine() ? x + width - cw : x;
                UiKit.roundRect(g, cx, y, cw, 48, 9, 0xFF3D5BE0);
                small(g, Component.translatable("smartphone.messages.card.request").getString().toUpperCase(java.util.Locale.ROOT), cx + 7, y + 5, 0xD0FFFFFF);
                if (diamond == null) diamond = new ItemStack(Items.DIAMOND);
                g.pose().pushMatrix();
                g.pose().translate(cx + 6, y + 13);
                g.pose().scale(0.7f, 0.7f);
                g.item(diamond, 0, 0);
                g.pose().popMatrix();
                g.pose().pushMatrix();
                g.pose().translate(cx + 19, y + 14);
                g.pose().scale(1.3f, 1.3f);
                Component amt = PhoneFont.bold(Component.literal(String.format(java.util.Locale.GERMANY, "%,d", amount)));
                g.text(UiKit.font(), amt, 0, 0, 0xFFFFFFFF, false);
                g.pose().popMatrix();
                int memoX = cx + 19 + (int) (UiKit.font().width(amt) * 1.3f) + 6;
                if (!memo.isEmpty()) small(g, "· " + UiKit.ellipsize(memo, (int) ((cx + cw - 6 - memoX) / 0.75f)), memoX, y + 18, 0xD8FFFFFF);
                S2C.RequestEntry r = open();
                if (canPay()) {
                    int bw = (cw - 15) / 2, by = y + 30;
                    boolean overL = my >= 0 && my - (showName ? 10 : 0) >= 30 && mx - (cx - x) < 7 + bw;
                    UiKit.roundRect(g, cx + 5, by, bw, 14, 7, overL ? 0x55FFFFFF : 0x38FFFFFF);
                    UiKit.roundRect(g, cx + 10 + bw, by, bw, 14, 7, !overL && my >= 0 && my - (showName ? 10 : 0) >= 30 ? 0xFFE8ECFF : 0xFFFFFFFF);
                    UiKit.textCentered(g, Component.translatable("smartphone.messages.card.decline"), cx + 5 + bw / 2, by + 3, 0xFFFFFFFF);
                    UiKit.textCentered(g, PhoneFont.bold(Component.translatable("smartphone.messages.card.pay")), cx + 10 + bw + bw / 2, by + 3, 0xFF2C3A8A);
                } else {
                    Component status = r == null ? Component.translatable("smartphone.messages.card.done")
                            : Component.translatable("smartphone.messages.card.waiting");
                    small(g, status.getString(), cx + 7, y + 35, r == null ? 0xFFB4F5C8 : 0xD8FFFFFF);
                }
            }

            public boolean clickable() {
                return canPay();
            }

            public void click(int mx, int my, int width) {
                int top = showName ? 10 : 0;
                if (my - top < 30) return;
                int cw = cardW(width), bw = (cw - 15) / 2;
                boolean pay = mx >= 10 + bw;
                ClientPlayNetworking.send(new C2S.PayRequestRespond(id, pay));
                UiKit.click();
            }
        };
    }

    private static long parse(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ location

    static UiKit.Row location(ChatApp chat, S2C.MessageEntry m, boolean showName) {
        String[] p = m.data().split("\\|");
        String dim = p.length > 0 ? p[0] : "minecraft:overworld";
        int bx = p.length > 1 ? (int) parse(p[1]) : 0, by = p.length > 2 ? (int) parse(p[2]) : 0, bz = p.length > 3 ? (int) parse(p[3]) : 0;
        return new UiKit.Row() {
            public int height(int width) {
                return (showName ? 10 : 0) + 52;
            }

            private int cardW(int width) {
                return (int) (width * 0.66);
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                if (showName) {
                    name(g, m.sender(), x, y);
                    y += 10;
                }
                int cw = cardW(width), cx = m.mine() ? x + width - cw : x;
                UiKit.roundRect(g, cx, y, cw, 50, 9, UiKit.SURFACE_2);
                // a little "map": land, a river and a pin
                g.enableScissor(cx, y, cx + cw, y + 28);
                UiKit.roundRect(g, cx, y, cw, 36, 9, 0xFF4E9A45);
                for (int i = 0; i < cw; i++) {
                    int ry = y + 18 - i / 3;
                    g.fill(cx + i, ry, cx + i + 1, ry + 7, 0xFF3C7FD6);
                }
                g.disableScissor();
                UiKit.circle(g, cx + cw / 2, y + 13, 4, 0xFFFFFFFF);
                UiKit.circle(g, cx + cw / 2, y + 13, 3, UiKit.RED);
                small(g, "📍 " + bx + ", " + by + ", " + bz, cx + 6, y + 31, UiKit.TEXT);
                boolean nav = ClientPhoneState.navigationTarget == -1 && ClientPhoneState.adhocTarget != null
                        && ClientPhoneState.adhocTarget.x() == bx && ClientPhoneState.adhocTarget.z() == bz;
                small(g, Component.translatable(nav ? "smartphone.messages.card.navigating" : "smartphone.messages.card.navigate").getString(),
                        cx + 6, y + 40, UiKit.BLUE);
            }

            public boolean clickable() {
                return true;
            }

            public void click(int mx, int my, int width) {
                ClientPhoneState.adhocTarget = new S2C.WaypointEntry(-1, m.sender(), dim, bx, by, bz);
                ClientPhoneState.navigationTarget = -1;
                UiKit.click();
                chat.refreshPhone();
            }
        };
    }

    /** A shared video: its first frame with a play button and the length; tap to play. */
    static UiKit.Row video(ChatApp chat, S2C.MessageEntry m, boolean showName) {
        String[] p = m.data().split("\\|");
        long id = p.length > 0 ? parse(p[0]) : 0;
        int frames = p.length > 1 ? (int) parse(p[1]) : 0, fps = p.length > 2 ? Math.max(1, (int) parse(p[2])) : 10;
        return new UiKit.Row() {
            private int cardW(int width) {
                return (int) (width * 0.72);
            }

            public int height(int width) {
                return (showName ? 10 : 0) + cardW(width) / 2 + 2;
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                if (showName) {
                    name(g, m.sender(), x, y);
                    y += 10;
                }
                int cw = cardW(width), ch = cw / 2, cx = m.mine() ? x + width - cw : x;
                var t = nl.smartphonemod.client.VideoCache.thumb(id);
                if (t == null) UiKit.roundRect(g, cx, y, cw, ch, 9, UiKit.SURFACE_2);
                else {
                    g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, t.texture(), cx, y, 0, 0, cw, ch, t.width(), t.height(), t.width(), t.height());
                    UiKit.cornerMask(g, cx, y, cw, ch, 9, UiKit.BG);
                }
                UiKit.circle(g, cx + cw / 2, y + ch / 2, 9, hovered ? 0xCC000000 : 0x99000000);
                UiKit.playIcon(g, cx + cw / 2 + 1, y + ch / 2, 9, 0xFFFFFFFF);
                String len = String.format(java.util.Locale.ROOT, "0:%02d", Math.round(frames / (float) fps));
                g.text(UiKit.font(), len, cx + cw - UiKit.font().width(len) - 5, y + ch - 11, 0xFFFFFFFF, true);
            }

            public boolean clickable() {
                return true;
            }

            public void click(int mx, int my, int width) {
                UiKit.click();
                chat.openApp(new VideoPlayerApp(id, m.mine()));
            }
        };
    }

    // ------------------------------------------------------------------ small rows

    static UiKit.Row meta(Component text) {
        return new UiKit.Row() {
            public int height(int width) {
                return 8;
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                int tw = (int) (UiKit.font().width(text) * 0.75f);
                small(g, text.getString(), x + width - tw - 2, y - 1, UiKit.TEXT_3);
            }
        };
    }

    static UiKit.Row typing() {
        return new UiKit.Row() {
            public int height(int width) {
                return 16;
            }

            public void draw(GuiGraphicsExtractor g, int x, int y, int width, boolean hovered, int mx, int my) {
                UiKit.roundRect(g, x, y, 30, 15, 7, UiKit.SURFACE_2);
                long t = System.currentTimeMillis() / 220;
                for (int i = 0; i < 3; i++) {
                    int c = (t % 3) == i ? UiKit.TEXT : UiKit.TEXT_3;
                    UiKit.circle(g, x + 9 + i * 6, y + 7, 2, c);
                }
            }
        };
    }
}
