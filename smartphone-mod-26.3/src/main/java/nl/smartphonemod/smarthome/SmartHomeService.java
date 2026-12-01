package nl.smartphonemod.smarthome;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.network.S2C;
import nl.smartphonemod.registry.ModBlocks;
import nl.smartphonemod.registry.ModSounds;
import nl.smartphonemod.server.PhoneServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Smart home: every smart switch is listed in the database (so the Home app shows it also when its chunk isn't loaded)
 * with its owner, name, room and whether it is on. The owner can always switch it; his friends (the people he added in
 * the Map app) too when the switch is shared; operators always.
 */
public final class SmartHomeService {
    private SmartHomeService() {}

    private static MinecraftServer server;

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> server = null);
    }

    static String dim(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    static ServerLevel level(String dimension) {
        if (server == null) return null;
        Identifier id = Identifier.tryParse(dimension);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    // ------------------------------------------------------------------ the block

    static void placed(ServerLevel level, SmartSwitchBlockEntity sw) {
        if (sw.name().isBlank()) sw.setName("Schakelaar");
        upsert(level, sw, level.getBlockState(sw.getBlockPos()).getValue(SmartSwitchBlock.POWERED), true);
    }

    static void removed(ServerLevel level, BlockPos pos) {
        if (!PhoneServer.isRunning()) return;
        String d = dim(level);
        BlockPos at = pos.immutable();
        PhoneServer.thenOnServer(PhoneServer.db().submit(c -> {
            String owner = null;
            try (PreparedStatement ps = c.prepareStatement("SELECT owner FROM smart_switches WHERE dim = ? AND x = ? AND y = ? AND z = ?")) {
                bind(ps, 1, d, at);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) owner = rs.getString(1);
                }
            }
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM smart_switches WHERE dim = ? AND x = ? AND y = ? AND z = ?")) {
                bind(ps, 1, d, at);
                ps.executeUpdate();
            }
            return owner;
        }), owner -> refresh(owner));
    }

    private static void bind(PreparedStatement ps, int from, String dim, BlockPos p) throws java.sql.SQLException {
        ps.setString(from, dim);
        ps.setInt(from + 1, p.getX());
        ps.setInt(from + 2, p.getY());
        ps.setInt(from + 3, p.getZ());
    }

    private static void upsert(ServerLevel level, SmartSwitchBlockEntity sw, boolean on, boolean tellOwner) {
        if (!PhoneServer.isRunning() || sw.owner() == null) return;
        String d = dim(level), owner = sw.owner().toString(), name = sw.name(), room = sw.room();
        boolean shared = sw.shared();
        BlockPos p = sw.getBlockPos().immutable();
        PhoneServer.thenOnServer(PhoneServer.db().submit(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT OR REPLACE INTO smart_switches(dim, x, y, z, owner, name, room, shared, powered) VALUES (?,?,?,?,?,?,?,?,?)")) {
                bind(ps, 1, d, p);
                ps.setString(5, owner);
                ps.setString(6, name);
                ps.setString(7, room);
                ps.setInt(8, shared ? 1 : 0);
                ps.setInt(9, on ? 1 : 0);
                return ps.executeUpdate();
            }
        }), n -> {
            if (tellOwner) refresh(owner);
        });
    }

    /** Switches it on or off: the block, its neighbours (redstone), a click sound and the list in the database. */
    public static void set(ServerLevel level, BlockPos pos, boolean on) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() != ModBlocks.SMART_SWITCH) return;
        if (state.getValue(SmartSwitchBlock.POWERED) != on) {
            level.setBlock(pos, state.setValue(SmartSwitchBlock.POWERED, on), Block.UPDATE_ALL);
            level.updateNeighborsAt(pos, state.getBlock());
            level.playSound(null, pos, ModSounds.TAP, SoundSource.BLOCKS, 0.7f, on ? 1.25f : 0.85f);
        }
        if (level.getBlockEntity(pos) instanceof SmartSwitchBlockEntity sw) {
            upsert(level, sw, on, false);
            if (sw.owner() != null) refresh(sw.owner().toString());
        }
    }

    // ------------------------------------------------------------------ who may switch

    private static boolean admin(ServerPlayer p) {
        return p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    /** Whether {@code player} may switch {@code sw}; answers on the server thread. */
    static void access(ServerPlayer player, SmartSwitchBlockEntity sw, Consumer<Boolean> answer) {
        if (sw.owner() == null || sw.owner().equals(player.getUUID()) || admin(player)) {
            answer.accept(true);
            return;
        }
        if (!sw.shared() || !PhoneServer.isRunning()) {
            answer.accept(false);
            return;
        }
        String owner = sw.owner().toString(), me = player.getUUID().toString();
        PhoneServer.then(PhoneServer.db().submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM friends WHERE owner = ? AND friend = ?")) {
                ps.setString(1, owner);
                ps.setString(2, me);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        }), player, (p, ok) -> answer.accept(ok));
    }

    // ------------------------------------------------------------------ the app

    private static final String VISIBLE = """
            SELECT s.dim, s.x, s.y, s.z, s.name, s.room, s.powered, s.owner, COALESCE(a.name, '?'), s.shared
            FROM smart_switches s LEFT JOIN accounts a ON a.uuid = s.owner
            WHERE s.owner = ? OR (s.shared = 1 AND s.owner IN (SELECT owner FROM friends WHERE friend = ?))""";

    public static void sendList(ServerPlayer player) {
        if (!PhoneServer.isRunning()) return;
        String me = player.getUUID().toString();
        boolean admin = admin(player);
        PhoneServer.then(PhoneServer.db().submit(c -> {
            List<S2C.SmartEntry> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(VISIBLE + " ORDER BY s.owner <> ?, s.room, s.name, s.x")) {
                ps.setString(1, me);
                ps.setString(2, me);
                ps.setString(3, me);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        BlockPos pos = new BlockPos(rs.getInt(2), rs.getInt(3), rs.getInt(4));
                        boolean mine = me.equals(rs.getString(8));
                        out.add(new S2C.SmartEntry(rs.getString(1), pos, rs.getString(5), rs.getString(6), rs.getInt(7) != 0,
                                rs.getString(9), mine, rs.getInt(10) != 0));
                    }
                }
            }
            return out;
        }), player, (p, list) -> ServerPlayNetworking.send(p, new S2C.SmartSwitches(list)));
    }

    private static void refresh(String owner) {
        if (owner == null) return;
        try {
            ServerPlayer p = PhoneServer.online(UUID.fromString(owner));
            if (p != null) sendList(p);
        } catch (IllegalArgumentException ignored) {}
    }

    /** One switch from the app: checks the right to switch it (in the database), loads its chunk and switches. */
    public static void toggle(ServerPlayer player, String dimension, BlockPos pos, boolean on) {
        ServerLevel level = level(dimension);
        if (level == null || !PhoneServer.isRunning()) return;
        BlockPos at = pos.immutable();
        String me = player.getUUID().toString();
        boolean admin = admin(player);
        PhoneServer.then(PhoneServer.db().submit(c -> {
            try (PreparedStatement ps = c.prepareStatement(VISIBLE + " AND s.dim = ? AND s.x = ? AND s.y = ? AND s.z = ?")) {
                ps.setString(1, me);
                ps.setString(2, me);
                bind(ps, 3, dimension, at);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        }), player, (p, allowed) -> {
            if (!allowed && !admin) return;
            level.getChunk(at.getX() >> 4, at.getZ() >> 4); // also when nobody is near
            if (level.getBlockState(at).getBlock() != ModBlocks.SMART_SWITCH) {
                removed(level, at); // gone (broken while its chunk wasn't loaded, or replaced): forget it
                sendList(p);
                return;
            }
            set(level, at, on);
            if (!(level.getBlockEntity(at) instanceof SmartSwitchBlockEntity sw && sw.owner() != null && sw.owner().equals(p.getUUID()))) {
                sendList(p);
            }
        });
    }

    /** All of your own switches in one room on or off. */
    public static void room(ServerPlayer player, String room, boolean on) {
        if (!PhoneServer.isRunning()) return;
        String me = player.getUUID().toString();
        PhoneServer.then(PhoneServer.db().submit(c -> {
            List<String[]> rows = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT dim, x, y, z FROM smart_switches WHERE owner = ? AND room = ?")) {
                ps.setString(1, me);
                ps.setString(2, room);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) rows.add(new String[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)});
                }
            }
            return rows;
        }), player, (p, rows) -> {
            for (String[] r : rows) {
                ServerLevel level = level(r[0]);
                if (level == null) continue;
                BlockPos at = new BlockPos(Integer.parseInt(r[1]), Integer.parseInt(r[2]), Integer.parseInt(r[3]));
                level.getChunk(at.getX() >> 4, at.getZ() >> 4);
                if (level.getBlockState(at).getBlock() == ModBlocks.SMART_SWITCH) set(level, at, on);
                else removed(level, at);
            }
            sendList(p);
        });
    }

    /** Name, room and sharing: only the owner (or an operator). */
    public static void edit(ServerPlayer player, String dimension, BlockPos pos, String name, String room, boolean shared) {
        ServerLevel level = level(dimension);
        if (level == null) return;
        BlockPos at = pos.immutable();
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        if (!(level.getBlockEntity(at) instanceof SmartSwitchBlockEntity sw)) return;
        if (sw.owner() != null && !sw.owner().equals(player.getUUID()) && !admin(player)) return;
        String n = SmartSwitchBlockEntity.clean(name, SmartSwitchBlockEntity.MAX_NAME);
        sw.setName(n.isBlank() ? "Schakelaar" : n);
        sw.setRoom(room);
        sw.setShared(shared);
        upsert(level, sw, level.getBlockState(at).getValue(SmartSwitchBlock.POWERED), true);
        if (sw.owner() == null || !sw.owner().equals(player.getUUID())) sendList(player);
        SmartphoneMod.LOGGER.debug("Smart switch {} renamed by {}", at, player.getName().getString());
    }
}
