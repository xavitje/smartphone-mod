package nl.smartphonemod.client;

import com.mojang.blaze3d.platform.InputConstants;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.client.platform.ClientPlatform;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** The phone hotkey (default P, changeable in Controls). Pressing it again inside the phone closes it. */
public final class PhoneKeys {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(SmartphoneMod.id("smartphone"));
    public static final KeyMapping OPEN = new KeyMapping("key.smartphone.open", InputConstants.KEY_P, CATEGORY);

    private PhoneKeys() {}

    public static void register() {
        ClientPlatform.KEYS.add(OPEN);
    }

    /**
     * Minecraft's "other players" screen is on P as well. Fabric only presses one of the two, NeoForge presses both.
     * With a phone on you the key is for the phone; without one it does what Minecraft does.
     */
    public static void claimKey(Minecraft mc) {
        if (mc.player == null || !WalkMode.hasPhone(mc)) return;
        for (KeyMapping other : mc.options.keyMappings) {
            if (other != OPEN && other.same(OPEN)) while (other.consumeClick()) { /* ours */ }
        }
    }

    public static void tick(Minecraft mc) {
        if (WalkMode.active()) return; // WalkMode reads the key itself
        while (OPEN.consumeClick()) {
            if (CameraMode.active()) {
                CameraMode.exitToPhone();
                continue;
            }
            // The server decides: it only opens the phone when there is one in your inventory.
            if (mc.gui.screen() == null && mc.player != null && ClientPlatform.canSend(C2S.OpenRequest.ID)) {
                ClientPlatform.send(C2S.OpenRequest.INSTANCE);
            }
        }
    }
}
