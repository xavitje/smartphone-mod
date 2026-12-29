package nl.smartphonemod.neoforge;

import nl.smartphonemod.client.SmartphoneClient;
import nl.smartphonemod.client.platform.ClientPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Only loaded on a client. */
final class SmartphoneNeoForgeClient implements ClientPlatform {
    static void init(IEventBus bus) {
        ClientPlatform.set(new SmartphoneNeoForgeClient());
        SmartphoneClient.init();

        bus.addListener(RegisterEvent.class, e -> {
            if (e.getRegistryKey().equals(ClientRegistries.MENU_SCREEN)) SmartphoneClient.registerContent();
        });
        bus.addListener(RegisterKeyMappingsEvent.class, e -> ClientPlatform.KEYS.forEach(e::register));
        bus.addListener(RegisterGuiLayersEvent.class, e -> ClientPlatform.HUD.forEach((id, draw) -> e.registerAboveAll(id, draw::accept)));

        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, e -> ClientPlatform.TICK_START.fire(l -> l.accept(Minecraft.getInstance())));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> ClientPlatform.TICK.fire(l -> l.accept(Minecraft.getInstance())));
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterLevel.class, e -> ClientPlatform.LEVEL_RENDERED.fire(Runnable::run));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> ClientPlatform.DISCONNECT.fire(l -> l.accept(Minecraft.getInstance())));
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }

    @Override
    public boolean serverKnows(CustomPacketPayload.Type<?> type) {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(type);
    }
}
