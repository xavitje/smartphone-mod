package nl.smartphonemod.server;

import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets other players see someone using their phone: the screen lights up and the arm comes up (1), or both arms hold
 * it up like a camera (2). A photo with the flash on flashes for everyone nearby. Purely cosmetic, so the server only
 * relays it to players who can see this player.
 */
public final class PhoneUseService {
    private static final Map<UUID, Integer> STATE = new ConcurrentHashMap<>();
    private static final double FLASH_RANGE = 48;

    private PhoneUseService() {}

    public static void init() {
        EntityTrackingEvents.START_TRACKING.register((tracked, viewer) -> {
            if (tracked instanceof ServerPlayer p) {
                int s = STATE.getOrDefault(p.getUUID(), 0);
                if (s > 0) ServerPlayNetworking.send(viewer, new S2C.PhoneUse(p.getId(), s));
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> STATE.remove(h.getPlayer().getUUID()));
    }

    public static void set(ServerPlayer player, int state) {
        state = Math.max(0, Math.min(2, state));
        Integer old = STATE.put(player.getUUID(), state);
        if (old != null && old == state) return;
        if (state == 0) STATE.remove(player.getUUID());
        if (!Cooldowns.tryUse(player.getUUID(), "phone_use", 100) && state != 0) return; // spam guard; "off" always goes out
        S2C.PhoneUse packet = new S2C.PhoneUse(player.getId(), state);
        for (ServerPlayer viewer : PlayerLookup.tracking(player)) ServerPlayNetworking.send(viewer, packet);
    }

    public static void flash(ServerPlayer player) {
        if (!Cooldowns.tryUse(player.getUUID(), "flash", 700)) return;
        S2C.Flash packet = new S2C.Flash(player.getId());
        for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
            if (viewer.distanceToSqr(player) <= FLASH_RANGE * FLASH_RANGE) ServerPlayNetworking.send(viewer, packet);
        }
    }
}
