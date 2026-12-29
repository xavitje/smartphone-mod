package nl.smartphonemod.fabric;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.network.Protocol;
import nl.smartphonemod.platform.DataMenuProvider;
import nl.smartphonemod.platform.Events;
import nl.smartphonemod.platform.Net;
import nl.smartphonemod.platform.Platform;
import nl.smartphonemod.registry.ModBlocks;
import nl.smartphonemod.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Collection;

public final class SmartphoneFabric implements ModInitializer, Platform {
    @Override
    public void onInitialize() {
        Platform.set(this);
        SmartphoneMod.registerContent();
        SmartphoneMod.init();

        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> ModItems.toolsTab().forEach(out::accept));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(out -> ModBlocks.functionalTab().forEach(out::accept));

        for (Net.Packet<?> p : Net.C2S.all()) serverbound(p);
        for (Net.Packet<?> p : Net.S2C.all()) declare(PayloadTypeRegistry.clientboundPlay(), p);
        checkVersion();

        ServerLifecycleEvents.SERVER_STARTING.register(s -> Events.SERVER_STARTING.fire(l -> l.accept(s)));
        ServerLifecycleEvents.SERVER_STARTED.register(s -> Events.SERVER_STARTED.fire(l -> l.accept(s)));
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> Events.SERVER_STOPPING.fire(l -> l.accept(s)));
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> Events.SERVER_STOPPED.fire(l -> l.accept(s)));
        ServerTickEvents.START_SERVER_TICK.register(s -> Events.TICK_START.fire(l -> l.accept(s)));
        ServerTickEvents.END_SERVER_TICK.register(s -> Events.TICK_END.fire(l -> l.accept(s)));
        ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> Events.JOIN.fire(l -> l.accept(h.getPlayer(), s)));
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> Events.LEAVE.fire(l -> l.accept(h.getPlayer(), s)));
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> Events.COMMANDS.fire(l -> l.accept(dispatcher)));
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> Events.CHUNK_LOAD.fire(l -> l.accept(level, chunk)));
        EntityTrackingEvents.START_TRACKING.register((entity, viewer) -> Events.START_TRACKING.fire(l -> l.accept(entity, viewer)));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> Events.ALLOW_DAMAGE.all(l -> l.allow(entity, source, amount)));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> Events.DEATH.fire(l -> l.accept(entity, source)));
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> Events.BREAK_BLOCK.all(l -> l.allow(level, player, pos)));
        UseBlockCallback.EVENT.register(Events::useBlock);
        UseItemCallback.EVENT.register(Events::useItem);
    }

    private static <T extends CustomPacketPayload> void serverbound(Net.Packet<T> p) {
        declare(PayloadTypeRegistry.serverboundPlay(), p);
        ServerPlayNetworking.registerGlobalReceiver(p.type(), (payload, ctx) -> Net.receivedOnServer(payload, ctx.player()));
    }

    private static <T extends CustomPacketPayload> void declare(PayloadTypeRegistry<RegistryFriendlyByteBuf> registry, Net.Packet<T> p) {
        if (p.maxSize() > 0) registry.registerLarge(p.type(), p.codec(), p.maxSize());
        else registry.register(p.type(), p.codec());
    }

    private static void checkVersion() {
        PayloadTypeRegistry.clientboundConfiguration().register(Protocol.Check.ID, Protocol.Check.CODEC);
        // Runs before Fabric's registry sync (same event, earlier phase): otherwise a client with an older version gets
        // Fabric's vague "unknown registry entries" error instead of this message.
        var early = SmartphoneMod.id("version_check");
        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register(early, (handler, server) -> {
            if (!ServerConfigurationNetworking.canSend(handler, Protocol.Check.ID)) handler.disconnect(Protocol.wrongVersion());
        });
    }

    // ------------------------------------------------------------------ Platform

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isModLoaded(String id) {
        return FabricLoader.getInstance().isModLoaded(id);
    }

    @Override
    public String modVersion() {
        return FabricLoader.getInstance().getModContainer(SmartphoneMod.MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    @Override
    public void send(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    @Override
    public Collection<ServerPlayer> watching(ServerPlayer player) {
        return PlayerLookup.tracking(player);
    }

    @Override
    public <M extends AbstractContainerMenu, D> MenuType<M> menuType(MenuFactory<M, D> factory, StreamCodec<? super RegistryFriendlyByteBuf, D> codec) {
        return new ExtendedMenuType<M, D>(factory::create, codec);
    }

    @Override
    public <D> void openMenu(ServerPlayer player, DataMenuProvider<D> provider, StreamCodec<? super RegistryFriendlyByteBuf, D> codec) {
        player.openMenu(new ExtendedMenuProvider<D>() {
            @Override
            public D getScreenOpeningData(ServerPlayer p) {
                return provider.getScreenOpeningData(p);
            }

            @Override
            public Component getDisplayName() {
                return provider.getDisplayName();
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inventory, Player p) {
                return provider.createMenu(id, inventory, p);
            }
        });
    }

    private Method lucko;
    private boolean luckoChecked;

    /** LuckPerms' Fabric permissions API when present, otherwise Fabric's own permission API, and finally operator level 2. */
    @Override
    public boolean hasPermission(ServerPlayer p, String node) {
        // 1) me.lucko.fabric.api.permissions.v0.Permissions.check(Entity, String, int) — what LuckPerms provides
        if (!luckoChecked) {
            luckoChecked = true;
            try {
                Class<?> c = Class.forName("me.lucko.fabric.api.permissions.v0.Permissions");
                lucko = c.getMethod("check", Entity.class, String.class, int.class);
                SmartphoneMod.LOGGER.info("Permissions via fabric-permissions-api (LuckPerms)");
            } catch (ReflectiveOperationException | LinkageError e) {
                lucko = null;
            }
        }
        if (lucko != null) {
            try {
                return (Boolean) lucko.invoke(null, p, node, 2);
            } catch (ReflectiveOperationException | RuntimeException e) {
                // fall through
            }
        }
        // 2) Fabric API's permission API (smartphone:cctv.view)
        try {
            return ((PermissionContextOwner) p).checkPermission(SmartphoneMod.id(node.substring("smartphone.".length())), PermissionLevel.GAMEMASTERS);
        } catch (ClassCastException | LinkageError e) {
            return p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
        }
    }
}
