package nl.smartphonemod.client.platform;

import nl.smartphonemod.platform.Event;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The client side of {@link nl.smartphonemod.platform.Platform}: what the client asks of its loader, and what the loader tells it. */
public interface ClientPlatform {
    /** Before the game looks at the keys. */
    Event<Consumer<Minecraft>> TICK_START = new Event<>();
    Event<Consumer<Minecraft>> TICK = new Event<>();
    /** May fire on a network thread. */
    Event<Consumer<Minecraft>> DISCONNECT = new Event<>();
    /** The world is drawn, the HUD is not. */
    Event<Runnable> LEVEL_RENDERED = new Event<>();
    /** Drawn on top of the HUD, in this order. */
    Map<Identifier, Consumer<GuiGraphicsExtractor>> HUD = new LinkedHashMap<>();
    List<KeyMapping> KEYS = new ArrayList<>();

    final class Holder {
        private static ClientPlatform instance;

        private Holder() {}
    }

    static void set(ClientPlatform platform) {
        Holder.instance = platform;
    }

    static void send(CustomPacketPayload payload) {
        Holder.instance.sendToServer(payload);
    }

    /** Whether the server has the mod (and so knows this packet). */
    static boolean canSend(CustomPacketPayload.Type<?> type) {
        return Holder.instance.serverKnows(type);
    }

    void sendToServer(CustomPacketPayload payload);

    boolean serverKnows(CustomPacketPayload.Type<?> type);
}
