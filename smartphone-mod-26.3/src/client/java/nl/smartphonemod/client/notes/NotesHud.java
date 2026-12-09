package nl.smartphonemod.client.notes;

import nl.smartphonemod.client.CameraMode;
import nl.smartphonemod.client.ui.PhoneFont;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Pinned notes on the screen while you play. */
public final class NotesHud {
    private NotesHud() {}

    public static void render(GuiGraphicsExtractor g) {
        DeltaTracker delta = g.deltaTracker();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden()) return;
        if (mc.gui.screen() instanceof NotesArrangeScreen) return; // it draws them itself
        if (CameraMode.active() || nl.smartphonemod.client.cctv.CctvView.active()) return; // keep those views clean
        var list = Notes.pinned();
        if (list.isEmpty()) return;
        int sw = g.guiWidth(), sh = g.guiHeight();
        PhoneFont.push();
        try {
            for (Notes.Note n : list) StickyNote.drawPinned(g, n, sw, sh, true, false);
        } finally {
            PhoneFont.pop();
        }
    }
}
