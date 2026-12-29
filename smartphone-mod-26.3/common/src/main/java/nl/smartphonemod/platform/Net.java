package nl.smartphonemod.platform;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Packets. The mod declares every packet once ({@link #C2S}, {@link #S2C}) and says who handles it; the loader reads
 * these lists. Handlers run on the server thread (C2S) or the client thread (S2C).
 */
public final class Net {
    /** One packet type. {@code maxSize} is 0 for a normal packet; larger ones are split up on the way. */
    public record Packet<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, int maxSize) {}

    public static final class Packets {
        private final Map<CustomPacketPayload.Type<?>, Packet<?>> all = new LinkedHashMap<>();

        public <T extends CustomPacketPayload> void register(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
            registerLarge(type, codec, 0);
        }

        public <T extends CustomPacketPayload> void registerLarge(CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, int maxSize) {
            all.put(type, new Packet<>(type, codec, maxSize));
        }

        public Iterable<Packet<?>> all() {
            return all.values();
        }
    }

    public static final Packets C2S = new Packets();
    public static final Packets S2C = new Packets();

    @FunctionalInterface
    public interface ServerHandler<T> {
        void handle(T payload, Context context);
    }

    public record Context(ServerPlayer player) {}

    private static final Map<CustomPacketPayload.Type<?>, ServerHandler<?>> SERVER = new HashMap<>();
    private static final Map<CustomPacketPayload.Type<?>, Consumer<?>> CLIENT = new HashMap<>();

    private Net() {}

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        Platform.get().send(player, payload);
    }

    public static <T extends CustomPacketPayload> void onServer(CustomPacketPayload.Type<T> type, ServerHandler<T> handler) {
        SERVER.put(type, handler);
    }

    /** Only called by client code; the client's handlers live here so the loader needs no client classes to look them up. */
    public static <T extends CustomPacketPayload> void onClient(CustomPacketPayload.Type<T> type, Consumer<T> handler) {
        CLIENT.put(type, handler);
    }

    @SuppressWarnings("unchecked")
    public static <T extends CustomPacketPayload> void receivedOnServer(T payload, ServerPlayer player) {
        var handler = (ServerHandler<T>) SERVER.get(payload.type());
        if (handler != null) handler.handle(payload, new Context(player));
    }

    @SuppressWarnings("unchecked")
    public static <T extends CustomPacketPayload> void receivedOnClient(T payload) {
        var handler = (Consumer<T>) CLIENT.get(payload.type());
        if (handler != null) handler.accept(payload);
    }
}
