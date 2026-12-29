package nl.smartphonemod.neoforge;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.cctv.CctvPerms;
import nl.smartphonemod.network.Protocol;
import nl.smartphonemod.platform.DataMenuProvider;
import nl.smartphonemod.platform.Events;
import nl.smartphonemod.platform.Net;
import nl.smartphonemod.platform.Platform;
import nl.smartphonemod.registry.ModBlocks;
import nl.smartphonemod.registry.ModItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

@Mod(SmartphoneMod.MOD_ID)
public final class SmartphoneNeoForge implements Platform {
    private final ModContainer container;
    private final Map<String, PermissionNode<Boolean>> permissions = new LinkedHashMap<>();

    public SmartphoneNeoForge(IEventBus bus, ModContainer container, Dist dist) {
        this.container = container;
        Platform.set(this);
        SmartphoneMod.init();

        // All registries are open during the whole round of RegisterEvents, so everything can go in at the first one we need.
        bus.addListener(RegisterEvent.class, e -> {
            if (e.getRegistryKey().equals(Registries.BLOCK)) SmartphoneMod.registerContent();
        });
        bus.addListener(BuildCreativeModeTabContentsEvent.class, e -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) ModItems.toolsTab().forEach(e::accept);
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) ModBlocks.functionalTab().forEach(e::accept);
        });
        bus.addListener(RegisterPayloadHandlersEvent.class, SmartphoneNeoForge::packets);
        bus.addListener(RegisterConfigurationTasksEvent.class, e -> {
            if (!e.getListener().hasChannel(Protocol.Check.ID)) e.getListener().disconnect(Protocol.wrongVersion());
        });

        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener(ServerStartingEvent.class, e -> Events.SERVER_STARTING.fire(l -> l.accept(e.getServer())));
        game.addListener(ServerStartedEvent.class, e -> Events.SERVER_STARTED.fire(l -> l.accept(e.getServer())));
        game.addListener(ServerStoppingEvent.class, e -> Events.SERVER_STOPPING.fire(l -> l.accept(e.getServer())));
        game.addListener(ServerStoppedEvent.class, e -> Events.SERVER_STOPPED.fire(l -> l.accept(e.getServer())));
        game.addListener(ServerTickEvent.Pre.class, e -> Events.TICK_START.fire(l -> l.accept(e.getServer())));
        game.addListener(ServerTickEvent.Post.class, e -> Events.TICK_END.fire(l -> l.accept(e.getServer())));
        game.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) Events.JOIN.fire(l -> l.accept(p, p.level().getServer()));
        });
        game.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) Events.LEAVE.fire(l -> l.accept(p, p.level().getServer()));
        });
        game.addListener(RegisterCommandsEvent.class, e -> Events.COMMANDS.fire(l -> l.accept(e.getDispatcher())));
        game.addListener(ChunkEvent.Load.class, e -> {
            if (e.getLevel() instanceof ServerLevel level) Events.CHUNK_LOAD.fire(l -> l.accept(level, e.getChunk()));
        });
        game.addListener(PlayerEvent.StartTracking.class, e -> {
            if (e.getEntity() instanceof ServerPlayer viewer) Events.START_TRACKING.fire(l -> l.accept(e.getTarget(), viewer));
        });
        game.addListener(LivingIncomingDamageEvent.class, e -> {
            if (!Events.ALLOW_DAMAGE.all(l -> l.allow(e.getEntity(), e.getSource(), e.getAmount()))) e.setCanceled(true);
        });
        // Last in line: another mod may still save the entity.
        game.addListener(EventPriority.LOWEST, LivingDeathEvent.class, e -> {
            if (!e.getEntity().level().isClientSide()) Events.DEATH.fire(l -> l.accept(e.getEntity(), e.getSource()));
        });
        game.addListener(BreakBlockEvent.class, e -> {
            if (e.getLevel() instanceof Level level && !Events.BREAK_BLOCK.all(l -> l.allow(level, e.getPlayer(), e.getPos()))) e.setCanceled(true);
        });
        game.addListener(PlayerInteractEvent.RightClickBlock.class, e -> {
            InteractionResult r = Events.useBlock(e.getEntity(), e.getLevel(), e.getHand(), e.getHitVec());
            if (r != InteractionResult.PASS) {
                e.setCancellationResult(r);
                e.setCanceled(true);
            }
        });
        game.addListener(PlayerInteractEvent.RightClickItem.class, e -> {
            InteractionResult r = Events.useItem(e.getEntity(), e.getLevel(), e.getHand());
            if (r != InteractionResult.PASS) {
                e.setCancellationResult(r);
                e.setCanceled(true);
            }
        });
        for (String node : CctvPerms.ALL) {
            permissions.put(node, new PermissionNode<>(SmartphoneMod.MOD_ID, node.substring("smartphone.".length()), PermissionTypes.BOOLEAN,
                    (player, id, context) -> player != null && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)));
        }
        game.addListener(PermissionGatherEvent.Nodes.class, e -> permissions.values().forEach(e::addNodes));

        if (dist.isClient()) SmartphoneNeoForgeClient.init(bus);
    }

    private static void packets(RegisterPayloadHandlersEvent event) {
        // Optional: a player without the right version gets our own message (Protocol) instead of a list of packet names.
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.configurationToClient(Protocol.Check.ID, Protocol.Check.CODEC, (payload, ctx) -> {});
        for (Net.Packet<?> p : Net.C2S.all()) toServer(registrar, p);
        for (Net.Packet<?> p : Net.S2C.all()) toClient(registrar, p);
    }

    private static <T extends CustomPacketPayload> void toServer(PayloadRegistrar registrar, Net.Packet<T> p) {
        registrar.playToServer(p.type(), p.codec(), (payload, ctx) -> Net.receivedOnServer(payload, (ServerPlayer) ctx.player()));
    }

    private static <T extends CustomPacketPayload> void toClient(PayloadRegistrar registrar, Net.Packet<T> p) {
        registrar.playToClient(p.type(), p.codec(), (payload, ctx) -> Net.receivedOnClient(payload));
    }

    // ------------------------------------------------------------------ Platform

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean isModLoaded(String id) {
        return ModList.get().isLoaded(id);
    }

    @Override
    public String modVersion() {
        return container.getModInfo().getVersion().toString();
    }

    @Override
    public void send(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    @Override
    public Collection<ServerPlayer> watching(ServerPlayer player) {
        return player.level().getChunkSource().chunkMap.getPlayersWatching(player);
    }

    @Override
    public boolean hasPermission(ServerPlayer player, String node) {
        return PermissionAPI.getPermission(player, permissions.get(node));
    }

    @Override
    public <M extends AbstractContainerMenu, D> MenuType<M> menuType(MenuFactory<M, D> factory, StreamCodec<? super RegistryFriendlyByteBuf, D> codec) {
        return IMenuTypeExtension.create((id, inventory, buf) -> factory.create(id, inventory, codec.decode(buf)));
    }

    @Override
    public <D> void openMenu(ServerPlayer player, DataMenuProvider<D> provider, StreamCodec<? super RegistryFriendlyByteBuf, D> codec) {
        player.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return provider.getDisplayName();
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inventory, Player p) {
                return provider.createMenu(id, inventory, p);
            }

            @Override
            public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buf) {
                codec.encode(buf, provider.getScreenOpeningData(player));
            }
        });
    }
}
