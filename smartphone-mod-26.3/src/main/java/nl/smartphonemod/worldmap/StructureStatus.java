package nl.smartphonemod.worldmap;

import nl.smartphonemod.server.PhoneServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the world itself says: whenever a chunk loads, the structures that really start there are "confirmed", and a
 * candidate spot whose chunk has none of its set's structures is "failed" (the game dropped it, e.g. bad terrain).
 * Writes are collected and stored in one go every few seconds (table worldmap_structures).
 */
public final class StructureStatus {
    public static final int POSSIBLE = 0, CONFIRMED = 1, FAILED = 2;

    /** Not yet written: key "dim|type|cx|cz" -> status. Failed spots use "set:<set id>" as type. */
    private static final Map<String, Integer> PENDING = new ConcurrentHashMap<>();
    /** Already known (written or pending), so a chunk that loads again costs nothing. */
    private static final Set<String> KNOWN = ConcurrentHashMap.newKeySet();
    private static int tick;

    private StructureStatus() {}

    public static void register() {
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> onLoad(level, chunk));
    }

    private static void onLoad(ServerLevel level, LevelChunk chunk) {
        inspect(level, chunk);
    }

    /** Looks at what really starts in a chunk (any status from STRUCTURE_STARTS on). */
    public static void inspect(ServerLevel level, net.minecraft.world.level.chunk.ChunkAccess chunk) {
        if (KNOWN.size() > 500_000) KNOWN.clear();
        String dim = level.dimension().identifier().toString();
        int cx = chunk.getPos().x(), cz = chunk.getPos().z();
        Map<Structure, net.minecraft.world.level.levelgen.structure.StructureStart> starts = chunk.getAllStarts();
        for (var e : starts.entrySet()) {
            if (e.getValue().getPieces().isEmpty()) continue;
            String id = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey(e.getKey()) instanceof net.minecraft.resources.Identifier k
                    ? k.toString() : null;
            if (id == null) continue;
            put(dim + "|" + id + "|" + cx + "|" + cz, CONFIRMED);
        }
        var state = level.getChunkSource().getGeneratorState();
        for (Holder<StructureSet> set : state.possibleStructureSets()) {
            if (!StructureFinder.isCandidateChunk(state, set.value().placement(), cx, cz)) continue;
            boolean any = false;
            for (var entry : set.value().structures()) {
                var s = starts.get(entry.structure().value());
                if (s != null && !s.getPieces().isEmpty()) { any = true; break; }
            }
            if (!any) {
                String setId = set.unwrapKey().map(k -> k.identifier().toString()).orElse("?");
                put(dim + "|set:" + setId + "|" + cx + "|" + cz, FAILED);
            }
        }
    }

    private static void put(String key, int status) {
        if (KNOWN.add(key + "#" + status)) PENDING.put(key, status);
    }

    /** Called every server tick: store what was collected (every 5 seconds). */
    public static void tick() {
        if (++tick % 100 != 0 || PENDING.isEmpty() || !PhoneServer.isRunning()) return;
        Map<String, Integer> batch = new HashMap<>(PENDING);
        batch.keySet().forEach(PENDING::remove);
        long now = System.currentTimeMillis();
        PhoneServer.db().transaction(tx -> {
            try (PreparedStatement ps = tx.prepareStatement(
                    "INSERT OR REPLACE INTO worldmap_structures(dimension, type, chunk_x, chunk_z, status, checked_at) VALUES (?,?,?,?,?,?)")) {
                for (var e : batch.entrySet()) {
                    String[] p = e.getKey().split("\\|");
                    ps.setString(1, p[0]);
                    ps.setString(2, p[1]);
                    ps.setInt(3, Integer.parseInt(p[2]));
                    ps.setInt(4, Integer.parseInt(p[3]));
                    ps.setInt(5, e.getValue());
                    ps.setLong(6, now);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    /** Known statuses in a chunk box: key "type|cx|cz" (or "set:<id>|cx|cz" for failed spots). Runs on the database thread. */
    public static Map<String, Integer> query(String dim, int cx0, int cz0, int cx1, int cz1) {
        Map<String, Integer> out = new HashMap<>();
        try {
            out.putAll(PhoneServer.db().submit(c -> {
                Map<String, Integer> m = new HashMap<>();
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT type, chunk_x, chunk_z, status FROM worldmap_structures WHERE dimension = ? AND chunk_x BETWEEN ? AND ? AND chunk_z BETWEEN ? AND ?")) {
                    ps.setString(1, dim);
                    ps.setInt(2, cx0);
                    ps.setInt(3, cx1);
                    ps.setInt(4, cz0);
                    ps.setInt(5, cz1);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) m.put(rs.getString(1) + "|" + rs.getInt(2) + "|" + rs.getInt(3), rs.getInt(4));
                    }
                }
                return m;
            }).get());
        } catch (Exception ignored) {}
        // plus what is not written yet
        String prefix = dim + "|";
        PENDING.forEach((k, v) -> {
            if (!k.startsWith(prefix)) return;
            String[] p = k.split("\\|");
            int x = Integer.parseInt(p[2]), z = Integer.parseInt(p[3]);
            if (x >= cx0 && x <= cx1 && z >= cz0 && z <= cz1) out.put(p[1] + "|" + x + "|" + z, v);
        });
        return out;
    }

    /** Confirmed structures of types the finder skips (e.g. from worldgen mods with their own placement). */
    public static List<String[]> confirmedOnly(Map<String, Integer> known) {
        List<String[]> out = new ArrayList<>();
        known.forEach((k, v) -> {
            if (v == CONFIRMED && !k.startsWith("set:")) out.add(k.split("\\|"));
        });
        return out;
    }
}
