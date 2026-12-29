package nl.smartphonemod.fabric;

import nl.smartphonemod.client.SmartphoneClient;
import nl.smartphonemod.client.platform.ClientPlatform;
import nl.smartphonemod.network.Protocol;
import nl.smartphonemod.platform.Net;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class SmartphoneFabricClient implements ClientModInitializer, ClientPlatform {
    @Override
    public void onInitializeClient() {
        ClientPlatform.set(this);
        SmartphoneClient.registerContent();
        SmartphoneClient.init();

        ClientPlatform.KEYS.forEach(KeyMappingHelper::registerKeyMapping);
        ClientPlatform.HUD.forEach((id, draw) -> HudElementRegistry.addLast(id, draw::accept));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> ClientPlatform.TICK_START.fire(l -> l.accept(mc)));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> ClientPlatform.TICK.fire(l -> l.accept(mc)));
        LevelRenderEvents.END_MAIN.register(ctx -> ClientPlatform.LEVEL_RENDERED.fire(Runnable::run));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> ClientPlatform.DISCONNECT.fire(l -> l.accept(mc)));

        // Version handshake: having this channel tells the server we run the same protocol (see Protocol).
        ClientConfigurationNetworking.registerGlobalReceiver(Protocol.Check.ID, (payload, ctx) -> {});
        for (Net.Packet<?> p : Net.S2C.all()) receive(p);
    }

    private static <T extends CustomPacketPayload> void receive(Net.Packet<T> p) {
        ClientPlayNetworking.registerGlobalReceiver(p.type(), (payload, ctx) -> Net.receivedOnClient(payload));
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }

    @Override
    public boolean serverKnows(CustomPacketPayload.Type<?> type) {
        return ClientPlayNetworking.canSend(type);
    }
}
