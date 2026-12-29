package nl.smartphonemod.client;

import nl.smartphonemod.client.platform.ClientPlatform;
import nl.smartphonemod.client.hud.Notifications;
import nl.smartphonemod.client.screen.AtmScreen;
import nl.smartphonemod.registry.ModMenus;
import net.minecraft.client.gui.screens.MenuScreens;

public final class SmartphoneClient {
    private SmartphoneClient() {}

    /** Puts screens, renderers and models in the client registries. The loader calls this while they are open. */
    public static void registerContent() {
        nl.smartphonemod.client.item.PhoneScreenModel.register();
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
    }

    public static void init() {
        ClientConfig.load();
        ClientNetworking.register();
        VideoRecorder.init();
        nl.smartphonemod.client.call.CallClient.init();
        PhoneKeys.register();
        nl.smartphonemod.board.NoticeBoardBlock.openScreen = nl.smartphonemod.client.block.NoticeBoardScreen::open;
        ClientPlatform.HUD.put(nl.smartphonemod.SmartphoneMod.id("pinned_notes"), nl.smartphonemod.client.notes.NotesHud::render);
        ClientPlatform.HUD.put(CameraMode.HUD_ID, CameraMode::render);
        ClientPlatform.HUD.put(Notifications.HUD_ID, Notifications::render);
        ClientPlatform.HUD.put(nl.smartphonemod.client.call.CallClient.HUD_ID, nl.smartphonemod.client.call.CallClient::render);
        ClientPlatform.HUD.put(nl.smartphonemod.SmartphoneMod.id("walk_mode"), WalkMode::render);
        ClientPlatform.HUD.put(nl.smartphonemod.SmartphoneMod.id("flash"), PhoneWorld::render);
        ClientPlatform.TICK_START.register(PhoneKeys::claimKey);
        ClientPlatform.TICK.register(mc -> {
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
