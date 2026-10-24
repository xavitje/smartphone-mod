package nl.smartphonemod.client.phone.apps;

import nl.smartphonemod.client.ClientPhoneState;
import nl.smartphonemod.client.ui.PhoneFont;
import nl.smartphonemod.client.ui.UiKit;
import nl.smartphonemod.network.S2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The widgets on the home screen: bank balance, parkour record and players nearby. */
final class HomeWidgets {
    private HomeWidgets() {}

    private static final int BG = 0x38FFFFFF, BG_HOVER = 0x52FFFFFF;
    private static ItemStack diamond;

    private static void card(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hovered) {
        UiKit.roundRect(g, x, y, w, h, 9, hovered ? BG_HOVER : BG);
    }

    private static void label(GuiGraphicsExtractor g, String key, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.7f, 0.7f);
        g.text(UiKit.font(), Component.translatable(key).getString().toUpperCase(Locale.ROOT), 0, 0, 0xC8FFFFFF, false);
        g.pose().popMatrix();
    }

    private static void big(GuiGraphicsExtractor g, Component c, int x, int y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(UiKit.font(), PhoneFont.bold(c), 0, 0, 0xFFFFFFFF, false);
        g.pose().popMatrix();
    }

    private static void small(GuiGraphicsExtractor g, Component c, int x, int y, int maxW, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.8f, 0.8f);
        g.text(UiKit.font(), UiKit.ellipsize(c.getString(), (int) (maxW / 0.8f)), 0, 0, color, false);
        g.pose().popMatrix();
    }

    static UiKit.Canvas bank(int w, Runnable open) {
        UiKit.Canvas c = new UiKit.Canvas(w, 44, (g, x, y, cw, ch, hovered, mx, my) -> {
            card(g, x, y, cw, ch, hovered);
            label(g, "smartphone.app.bank", x + 7, y + 6);
            if (diamond == null) diamond = new ItemStack(Items.DIAMOND);
            g.pose().pushMatrix();
            g.pose().translate(x + 6, y + 16);
            g.pose().scale(0.7f, 0.7f);
            g.item(diamond, 0, 0);
            g.pose().popMatrix();
            String amount = ClientPhoneState.balanceKnown ? String.format(Locale.GERMANY, "%,d", ClientPhoneState.balance) : "···";
            float scale = Math.min(1.45f, (cw - 26) / (float) Math.max(1, UiKit.font().width(PhoneFont.bold(Component.literal(amount)))));
            big(g, Component.literal(amount), x + 19, y + 17, scale);
            long requests = ClientPhoneState.requests.stream().filter(S2C.RequestEntry::incoming).count();
            Component sub;
            int color = 0xD8FFFFFF;
            if (requests > 0) {
                sub = Component.translatable("smartphone.home.widget.requests", requests);
                color = 0xFFFFD27A;
            } else if (!ClientPhoneState.history.isEmpty()) {
                S2C.TxEntry tx = ClientPhoneState.history.get(0);
                String sign = tx.amount() >= 0 ? "+" : "−";
                sub = Component.literal(sign + Math.abs(tx.amount()) + (tx.counterparty().isBlank() ? "" : " · " + tx.counterparty()));
                if (tx.amount() >= 0) color = 0xFF7DFFB3;
            } else {
                sub = Component.translatable("smartphone.home.widget.open");
            }
            small(g, sub, x + 7, y + 33, cw - 12, color);
        });
        c.onClick(open);
        return c;
    }

    static UiKit.Canvas parkour(int w, Runnable open) {
        UiKit.Canvas c = new UiKit.Canvas(w, 44, (g, x, y, cw, ch, hovered, mx, my) -> {
            card(g, x, y, cw, ch, hovered);
            label(g, "smartphone.app.parkour", x + 7, y + 6);
            S2C.ParkourCourses data = ClientPhoneState.parkour;
            S2C.ParkourCourse best = data == null ? null : data.courses().stream().filter(k -> k.myBest() > 0)
                    .min(Comparator.comparingInt(k -> k.myRank() <= 0 ? Integer.MAX_VALUE : k.myRank())).orElse(null);
            if (best != null) {
                big(g, Component.literal(ParkourApp.time(best.myBest())), x + 7, y + 17, 1.3f);
                small(g, Component.literal((best.myRank() > 0 ? "#" + best.myRank() + " · " : "") + best.display()), x + 7, y + 33, cw - 12, 0xD8FFFFFF);
            } else {
                int n = data == null ? 0 : data.courses().size();
                big(g, Component.literal("–:––"), x + 7, y + 17, 1.3f);
                small(g, n == 0 ? Component.translatable("smartphone.home.widget.no_courses")
                        : Component.translatable("smartphone.home.widget.courses", n), x + 7, y + 33, cw - 12, 0xD8FFFFFF);
            }
        });
        c.onClick(open);
        return c;
    }

    /** Arrow pointing from where you look to where something is (8 directions). */
    private static String arrow(Player me, double dx, double dz) {
        double target = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = net.minecraft.util.Mth.wrapDegrees(target - me.getYRot());
        String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        return arrows[(int) Math.floorMod(Math.round(rel / 45.0), 8)];
    }

    static UiKit.Canvas nearby(int w, Runnable open) {
        UiKit.Canvas c = new UiKit.Canvas(w, 34, (g, x, y, cw, ch, hovered, mx, my) -> {
            card(g, x, y, cw, ch, hovered);
            label(g, "smartphone.home.widget.nearby", x + 7, y + 6);
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;
            Player me = mc.player;
            List<? extends Player> others = mc.level.players().stream().filter(p -> p != me && !p.isSpectator())
                    .sorted(Comparator.comparingDouble(p -> p.distanceToSqr(me))).limit(2).toList();
            if (others.isEmpty()) {
                small(g, Component.translatable("smartphone.home.widget.nobody"), x + 7, y + 18, cw - 12, 0xD8FFFFFF);
                return;
            }
            int cx = x + 7;
            for (Player p : others) {
                int dist = (int) Math.round(p.distanceTo(me));
                String text = p.getName().getString() + "  " + dist + " m " + arrow(me, p.getX() - me.getX(), p.getZ() - me.getZ());
                UiKit.circle(g, cx + 3, y + 21, 3, UiKit.avatarColor(p.getName().getString()));
                g.text(UiKit.font(), text, cx + 9, y + 17, 0xFFFFFFFF, false);
                cx += (cw - 14) / 2;
            }
        });
        c.onClick(open);
        return c;
    }
}
