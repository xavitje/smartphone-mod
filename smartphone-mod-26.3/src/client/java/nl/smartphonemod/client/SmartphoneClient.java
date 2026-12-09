package nl.smartphonemod.client;

import nl.smartphonemod.client.hud.Notifications;
import nl.smartphonemod.client.screen.AtmScreen;
import nl.smartphonemod.registry.ModMenus;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.gui.screens.MenuScreens;

public final class SmartphoneClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientConfig.load();
        ClientNetworking.register();
        nl.smartphonemod.client.item.PhoneScreenModel.register();
        VideoRecorder.init();
        nl.smartphonemod.client.call.CallClient.init();
        PhoneKeys.register();
        // 26.4: screens and renderers live in client registries.
        var MENUS = (net.minecraft.core.WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) net.minecraft.client.core.registries.BuiltInClientRegistries.MENU_SCREEN;
        var BER = (net.minecraft.core.WritableRegistry<net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<?, ?>>) net.minecraft.client.core.registries.BuiltInClientRegistries.BLOCK_ENTITY_RENDERER;
        MenuScreens.register(MENUS, ModMenus.ATM, AtmScreen::new);
        MenuScreens.register(MENUS, ModMenus.STORAGE, nl.smartphonemod.client.screen.StorageScreen::new);
        net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(BER, nl.smartphonemod.registry.ModBlockEntities.CCTV_CAMERA,
                nl.smartphonemod.client.cctv.CctvCameraRenderer::new);
        net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(BER, nl.smartphonemod.registry.ModBlockEntities.ATM,
                nl.smartphonemod.client.block.AtmRenderer::new);
        net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(BER, nl.smartphonemod.registry.ModBlockEntities.STORAGE_HUB,
                nl.smartphonemod.client.block.StorageHubRenderer::new);
        net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(BER, nl.smartphonemod.registry.ModBlockEntities.NOTICE_BOARD,
                nl.smartphonemod.client.block.NoticeBoardRenderer::new);
        net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(BER, nl.smartphonemod.registry.ModBlockEntities.SMART_SWITCH,
                nl.smartphonemod.client.block.SmartSwitchRenderer::new);
        nl.smartphonemod.board.NoticeBoardBlock.openScreen = nl.smartphonemod.client.block.NoticeBoardScreen::open;
        HudElementRegistry.addLast(nl.smartphonemod.SmartphoneMod.id("pinned_notes"), nl.smartphonemod.client.notes.NotesHud::render);
        HudElementRegistry.addLast(CameraMode.HUD_ID, CameraMode::render);
        HudElementRegistry.addLast(Notifications.HUD_ID, Notifications::render);
        HudElementRegistry.addLast(nl.smartphonemod.client.call.CallClient.HUD_ID, nl.smartphonemod.client.call.CallClient::render);
        HudElementRegistry.addLast(nl.smartphonemod.SmartphoneMod.id("walk_mode"), WalkMode::render);
        HudElementRegistry.addLast(nl.smartphonemod.SmartphoneMod.id("flash"), PhoneWorld::render);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            CameraCapture.tick(mc);
            CameraMode.tick(mc);
            PhoneWorld.tick(mc);
            WalkMode.tick(mc);
            PhoneKeys.tick(mc);
            ClockState.tick();
            nl.smartphonemod.client.call.CallClient.tick(mc);
            nl.smartphonemod.client.cctv.CctvView.tick(mc);
            nl.smartphonemod.client.cctv.CctvReplay.tick();
            nl.smartphonemod.client.cctv.CctvMp4.tick(mc);
        });
    }
}
