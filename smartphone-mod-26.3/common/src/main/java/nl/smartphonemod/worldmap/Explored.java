package nl.smartphonemod.worldmap;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.server.PhoneServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.ByteBuffer;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per player and per dimension: which parts of the world they have been near (cells of 64×64 blocks, grouped in
 * regions of 32×32 cells = 2048 blocks). Whatever a player once had within their map range stays visible to them.
 * Kept in memory while online and stored in the database (table worldmap_explored).
 */
public final class Explored {
    public static final int CELL = 64, REGION_CELLS = 32, REGION = CELL * REGION_CELLS;

    private static final class Mem {
        final Map<String, Map<Long, long[]>> dims = new HashMap<>();
        /** Same, for structures (their range is smaller). */
        final Map<String, Map<Long, long[]>> sdims = new HashMap<>();
        final Set<String> dirty = new HashSet<>();
        volatile boolean loaded;
    }

    private static final Map<UUID, Mem> PLAYERS = new ConcurrentHashMap<>();

    private Explored() {}

    static long key(int rx, int rz) {
        return ((long) rx << 32) | (rz & 0xFFFFFFFFL);
    }

    /** Loads a player's memory from the database (async). */
    public static void load(UUID player) {
        Mem mem = new Mem();
        PLAYERS.put(player, mem);
        PhoneServer.db().submit(c -> {
            Map<String, Map<Long, long[]>> out = new HashMap<>(), sout = new HashMap<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT dimension, region_x, region_z, biome_bits, structure_bits FROM worldmap_explored WHERE player = ?")) {
                ps.setString(1, player.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        byte[] bits = rs.getBytes(4);
                        long[] longs = new long[REGION_CELLS * REGION_CELLS / 64];
                        if (bits != null) ByteBuffer.wrap(bits).asLongBuffer().get(longs, 0, Math.min(longs.length, bits.length / 8));
                        out.computeIfAbsent(rs.getString(1), k -> new HashMap<>()).put(key(rs.getInt(2), rs.getInt(3)), longs);
                        byte[] sbits = rs.getBytes(5);
                        long[] slongs = new long[REGION_CELLS * REGION_CELLS / 64];
                        if (sbits != null) ByteBuffer.wrap(sbits).asLongBuffer().get(slongs, 0, Math.min(slongs.length, sbits.length / 8));
                        sout.computeIfAbsent(rs.getString(1), k -> new HashMap<>()).put(key(rs.getInt(2), rs.getInt(3)), slongs);
                    }
                }
            }
            return List.of(out, sout);
        }).whenComplete((both, err) -> {
            if (err != null) SmartphoneMod.LOGGER.warn("Could not load explored map area", err);
            PhoneServer.server().execute(() -> {
                if (both != null) synchronized (mem) {
                    // merge: anything marked before loading finished is kept
                    merge(mem.dims, both.get(0));
                    merge(mem.sdims, both.get(1));
                }
                mem.loaded = true;
            });
        });
    }

    private static void merge(Map<String, Map<Long, long[]>> into, Map<String, Map<Long, long[]>> data) {
        data.forEach((dim, regions) -> regions.forEach((k, bits) -> {
            long[] cur = into.computeIfAbsent(dim, d -> new HashMap<>()).get(k);
            if (cur == null) into.get(dim).put(k, bits);
            else for (int i = 0; i < cur.length; i++) cur[i] |= bits[i];
        }));
    }

    /** Marks the cells within range of the player for biomes and for structures (server thread). */
    public static void mark(ServerPlayer p, int radius, int structureRadius) {
        Mem mem = PLAYERS.get(p.getUUID());
        if (mem == null) return;
        mark(mem, mem.dims, p, radius);
        if (structureRadius > 0) mark(mem, mem.sdims, p, structureRadius);
    }

    private static void mark(Mem mem, Map<String, Map<Long, long[]>> all, ServerPlayer p, int radius) {
        String dim = p.level().dimension().identifier().toString();
        double px = p.getX(), pz = p.getZ();
        int c0x = Math.floorDiv((int) px - radius, CELL), c1x = Math.floorDiv((int) px + radius, CELL);
        int c0z = Math.floorDiv((int) pz - radius, CELL), c1z = Math.floorDiv((int) pz + radius, CELL);
        long r2 = (long) (radius + CELL / 2) * (radius + CELL / 2);
        synchronized (mem) {
            Map<Long, long[]> regions = all.computeIfAbsent(dim, d -> new HashMap<>());
            for (int cz = c0z; cz <= c1z; cz++) {
                for (int cx = c0x; cx <= c1x; cx++) {
                    double dx = cx * CELL + CELL / 2.0 - px, dz = cz * CELL + CELL / 2.0 - pz;
                    if (dx * dx + dz * dz > r2) continue;
                    int rx = Math.floorDiv(cx, REGION_CELLS), rz = Math.floorDiv(cz, REGION_CELLS);
                    long[] bits = regions.computeIfAbsent(key(rx, rz), k -> new long[REGION_CELLS * REGION_CELLS / 64]);
                    int i = Math.floorMod(cz, REGION_CELLS) * REGION_CELLS + Math.floorMod(cx, REGION_CELLS);
                    long bit = 1L << (i & 63);
                    if ((bits[i >> 6] & bit) == 0) {
                        bits[i >> 6] |= bit;
                        mem.dirty.add(dim + "|" + rx + "|" + rz);
                    }
                }
            }
        }
    }

    /** A copy of a player's explored cells in one dimension, for the worker threads. */
    public static Map<Long, long[]> snapshot(UUID player, String dim) {
        return snapshot(player, dim, false);
    }

    public static Map<Long, long[]> snapshot(UUID player, String dim, boolean structures) {
        Mem mem = PLAYERS.get(player);
        Map<Long, long[]> out = new HashMap<>();
        if (mem == null) return out;
        synchronized (mem) {
            Map<Long, long[]> regions = (structures ? mem.sdims : mem.dims).get(dim);
            if (regions != null) regions.forEach((k, v) -> out.put(k, v.clone()));
        }
        return out;
    }

    public static boolean explored(Map<Long, long[]> snap, int blockX, int blockZ) {
        int cx = Math.floorDiv(blockX, CELL), cz = Math.floorDiv(blockZ, CELL);
        long[] bits = snap.get(key(Math.floorDiv(cx, REGION_CELLS), Math.floorDiv(cz, REGION_CELLS)));
        if (bits == null) return false;
        int i = Math.floorMod(cz, REGION_CELLS) * REGION_CELLS + Math.floorMod(cx, REGION_CELLS);
        return (bits[i >> 6] & (1L << (i & 63))) != 0;
    }

    /** Writes changed regions to the database. {@code drop}: also forget the player (they left). */
    public static void save(UUID player, boolean drop) {
        Mem mem = drop ? PLAYERS.remove(player) : PLAYERS.get(player);
        if (mem == null || !mem.loaded) return;
        Map<String, byte[][]> rows = new HashMap<>();
        synchronized (mem) {
            for (String d : mem.dirty) {
                String[] p = d.split("\\|");
                long k = key(Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                long[] bits = mem.dims.getOrDefault(p[0], Map.of()).get(k);
                long[] sbits = mem.sdims.getOrDefault(p[0], Map.of()).get(k);
                rows.put(d, new byte[][]{bytes(bits), bytes(sbits)});
            }
            mem.dirty.clear();
        }
        if (rows.isEmpty()) return;
        PhoneServer.db().transaction(tx -> {
            try (PreparedStatement ps = tx.prepareStatement("""
                    INSERT INTO worldmap_explored(player, dimension, region_x, region_z, biome_bits, structure_bits) VALUES (?,?,?,?,?,?)
                    ON CONFLICT(player, dimension, region_x, region_z) DO UPDATE SET biome_bits = excluded.biome_bits, structure_bits = excluded.structure_bits""")) {
                for (var e : rows.entrySet()) {
                    String[] p = e.getKey().split("\\|");
                    ps.setString(1, player.toString());
                    ps.setString(2, p[0]);
                    ps.setInt(3, Integer.parseInt(p[1]));
                    ps.setInt(4, Integer.parseInt(p[2]));
                    ps.setBytes(5, e.getValue()[0]);
                    ps.setBytes(6, e.getValue()[1]);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    private static byte[] bytes(long[] bits) {
        if (bits == null) bits = new long[REGION_CELLS * REGION_CELLS / 64];
        ByteBuffer b = ByteBuffer.allocate(bits.length * 8);
        b.asLongBuffer().put(bits);
        return b.array();
    }

    public static void saveAll() {
        for (UUID id : PLAYERS.keySet()) save(id, false);
    }

    /** Admin: forget what a player has explored (in one dimension, or everywhere). */
    public static void forget(UUID player, String dim) {
        Mem mem = PLAYERS.get(player);
        if (mem != null) synchronized (mem) {
            if (dim == null) { mem.dims.clear(); mem.sdims.clear(); }
            else { mem.dims.remove(dim); mem.sdims.remove(dim); }
            mem.dirty.removeIf(d -> dim == null || d.startsWith(dim + "|"));
        }
        PhoneServer.db().transaction(tx -> {
            try (PreparedStatement ps = tx.prepareStatement(dim == null ? "DELETE FROM worldmap_explored WHERE player = ?"
                    : "DELETE FROM worldmap_explored WHERE player = ? AND dimension = ?")) {
                ps.setString(1, player.toString());
                if (dim != null) ps.setString(2, dim);
                ps.executeUpdate();
            }
            return null;
        });
    }
}
