package nl.smartphonemod.client;

import nl.smartphonemod.client.call.CallClient;
import nl.smartphonemod.client.hud.Notifications;
import nl.smartphonemod.client.notes.NotesHud;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Everything the mod draws over the game while no screen is in the way, from bottom to top. */
public final class PhoneHud {
    private PhoneHud() {}

    public static void render(GuiGraphicsExtractor g) {
        NotesHud.render(g);
        CameraMode.render(g);
        Notifications.render(g);
        CallClient.render(g);
        WalkMode.render(g);
        PhoneWorld.render(g);
    }
}
