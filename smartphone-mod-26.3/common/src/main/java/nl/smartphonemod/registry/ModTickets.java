package nl.smartphonemod.registry;

import nl.smartphonemod.SmartphoneMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.TicketType;

/** Reasons for the mod to keep a chunk loaded. */
public final class ModTickets {
    /** Linked chests, for as long as a hub needs them. */
    public static final TicketType STORAGE = register("storage", new TicketType(100L, TicketType.FLAG_LOADING));
    /** A camera's own chunk, so it always has a picture. */
    public static final TicketType CCTV_KEEP = register("cctv", new TicketType(0L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION));
    /** The surroundings of a camera somebody is watching. */
    public static final TicketType CCTV_VIEW = register("cctv_view", new TicketType(60L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION));

    private ModTickets() {}

    private static TicketType register(String name, TicketType type) {
        return Registry.register(BuiltInRegistries.TICKET_TYPE, SmartphoneMod.id(name), type);
    }

    public static void register() {}
}
