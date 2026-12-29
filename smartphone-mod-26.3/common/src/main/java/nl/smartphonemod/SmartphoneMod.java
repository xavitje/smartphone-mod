package nl.smartphonemod;

import nl.smartphonemod.platform.Events;
import nl.smartphonemod.config.SmartphoneConfig;
import nl.smartphonemod.network.ModNetworking;
import nl.smartphonemod.registry.ModBlockEntities;
import nl.smartphonemod.registry.ModBlocks;
import nl.smartphonemod.registry.ModItems;
import nl.smartphonemod.registry.ModMenus;
import nl.smartphonemod.registry.ModSounds;
import nl.smartphonemod.registry.ModTickets;
import nl.smartphonemod.server.AdminCommands;
import nl.smartphonemod.server.EconomyService;
import nl.smartphonemod.server.GpsService;
import nl.smartphonemod.server.PhoneDatabase;
import nl.smartphonemod.server.PhoneServer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SmartphoneMod {
    public static final String MOD_ID = "smartphone";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    private SmartphoneMod() {}

    /** Puts everything in the game's registries. The loader calls this while they are open. */
    public static void registerContent() {
        ModSounds.register();
        ModItems.register();
        ModBlocks.register();
        ModBlockEntities.register();
        ModMenus.register();
        ModTickets.register();
    }

    /** Everything else; needs nothing from the registries yet. */
    public static void init() {
        SmartphoneConfig.load();

        ModNetworking.registerPayloadTypes();
        ModNetworking.registerServerReceivers();
        nl.smartphonemod.storage.StorageService.register();
        nl.smartphonemod.parkour.ParkourService.register();
        nl.smartphonemod.cctv.CctvService.register();
        nl.smartphonemod.server.CallService.register();
        nl.smartphonemod.smarthome.SmartHomeService.register();
        nl.smartphonemod.smarthome.Flashlight.register();
        nl.smartphonemod.server.PhoneUseService.init();
        nl.smartphonemod.worldmap.WorldMapService.register();

        // One database per world, kept inside the world folder: <world>/smartphone/smartphone.db
        Events.SERVER_STARTING.register(server -> {
            var dir = server.getWorldPath(LevelResource.ROOT).resolve(MOD_ID);
            PhoneServer.start(server, PhoneDatabase.open(dir.resolve("smartphone.db")));
        });
        // Day tracking needs the overworld, which only exists once the server has started.
        Events.SERVER_STARTED.register(server -> {
            EconomyService.start();
            nl.smartphonemod.server.BackupService.start();
        });
        Events.SERVER_STOPPED.register(server -> PhoneServer.stop());

        Events.JOIN.register((p, server) -> PhoneServer.onJoin(p));
        Events.LEAVE.register((p, server) -> PhoneServer.onLeave(p));
        Events.TICK_START.register(s -> nl.smartphonemod.server.Perf.tick());
        Events.TICK_END.register(nl.smartphonemod.server.Perf.timed("gps", GpsService::tick)::accept);
        Events.TICK_END.register(nl.smartphonemod.server.Perf.timed("economy", EconomyService::tick)::accept);
        Events.TICK_END.register(nl.smartphonemod.server.JobService::tick);
        Events.TICK_END.register(nl.smartphonemod.server.BackupService::tick);
        Events.COMMANDS.register(dispatcher -> {
            AdminCommands.register(dispatcher);
            nl.smartphonemod.parkour.ParkourCommands.register(dispatcher);
        });

        LOGGER.info("Smartphone initialised");
    }
}
