package nl.smartphonemod.platform;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Path;
import java.util.Collection;

/**
 * Everything the mod asks of its loader. Fabric and NeoForge each have one implementation; all other code in common/
 * is loader-free. Things the loader tells the mod go through {@link Events} and packets through {@link Net}.
 */
public interface Platform {
    static Platform get() {
        return Holder.instance;
    }

    /** Called first thing by the loader's own entry point. */
    static void set(Platform platform) {
        Holder.instance = platform;
    }

    final class Holder {
        private static Platform instance;

        private Holder() {}
    }

    Path configDir();

    boolean isModLoaded(String id);

    String modVersion();

    void send(ServerPlayer player, CustomPacketPayload payload);

    /** Everyone who can see this player (not the player). */
    Collection<ServerPlayer> watching(ServerPlayer player);

    /** A permission mod's answer for a node such as "smartphone.cctv.view"; operators have it by default. */
    boolean hasPermission(ServerPlayer player, String node);
}
