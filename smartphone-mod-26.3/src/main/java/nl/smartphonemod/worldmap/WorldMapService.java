package nl.smartphonemod.worldmap;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.cctv.CctvPerms;
import nl.smartphonemod.config.SmartphoneConfig;
import nl.smartphonemod.network.S2C;
import nl.smartphonemod.server.PhoneServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * World map (phase A: biomes). The server computes biome tiles with its own world generator on background threads,
 * keeps them on disk, and sends each player only the part they may see: a circle around them plus what they explored.
 * Admins ({@code smartphone.worldmap.admin}, or operators) see everything. The seed never leaves the server.
 */
public final class WorldMapService {
    public static final String ADMIN = "smartphone.worldmap.admin";
    private static final int MAX_PER_REQUEST = 32;

    private static ThreadPoolExecutor executor;
    private static Path cacheRoot;
    private static final Map<String, String> FINGERPRINTS = new ConcurrentHashMap<>();
    private static final Map<String, CompletableFuture<Tile>> IN_FLIGHT = new ConcurrentHashMap<>();
    private static final Map<UUID, AtomicInteger> GENERATION = new ConcurrentHashMap<>();
    private static final Map<UUID, AtomicInteger> PENDING = new ConcurrentHashMap<>();
    private static final AtomicLong MADE = new AtomicLong(), MADE_NS = new AtomicLong(), FROM_CACHE = new AtomicLong(), CACHE_BYTES = new AtomicLong();
    private static final AtomicBoolean EVICTING = new AtomicBoolean();
    private static int tick;

    private WorldMapService() {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(WorldMapService::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            Explored.saveAll();
            if (executor != null) executor.shutdownNow();
            pregen = null;
            executor = null;
            FINGERPRINTS.clear();
            IN_FLIGHT.clear();
        });
        ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> s.execute(() -> Explored.load(h.getPlayer().getUUID())));
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> s.execute(() -> {
            UUID id = h.getPlayer().getUUID();
            cancel(id);
            INFO_ADMIN.remove(id);
            Explored.save(id, true);
        }));
        StructureStatus.register();
        ServerTickEvents.END_SERVER_TICK.register(nl.smartphonemod.server.Perf.timed("worldmap", WorldMapService::tick)::accept);
    }

    private static SmartphoneConfig cfg() {
        return SmartphoneConfig.get();
    }

    private static void start(MinecraftServer server) {
        cacheRoot = server.getWorldPath(LevelResource.ROOT).resolve("smartphone").resolve("worldmap");
        int threads = Math.max(1, Math.min(8, cfg().worldMapThreads));
        AtomicInteger n = new AtomicInteger();
        executor = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "Smartphone-WorldMap-" + n.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        executor.allowCoreThreadTimeOut(true);
        executor.execute(WorldMapService::measureCache);
    }

    private static void tick(MinecraftServer server) {
        StructureStatus.tick();
        pregenTick(server);
        if (++tick % 40 != 0) return;
        if (cfg().worldMapRememberExplored) {
            int r = cfg().worldMapRadius;
            int sr = cfg().worldMapStructureRadius;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                Explored.mark(p, r, sr);
                // became admin or lost it (op/deop, LuckPerms): tell their phone
                Boolean was = INFO_ADMIN.get(p.getUUID());
                if (was != null && was != isAdmin(p)) sendInfo(p);
            }
        }
        if (tick % 1200 == 0) Explored.saveAll();
    }

    public static boolean isAdmin(ServerPlayer p) {
        return CctvPerms.has(p, ADMIN);
    }

    private static String shortName(String dim) {
        return dim.startsWith("minecraft:") ? dim.substring(10) : dim;
    }

    private static boolean dimAllowed(String dim) {
        List<String> dims = cfg().worldMapDimensions;
        return dims == null || dims.contains(shortName(dim)) || dims.contains(dim);
    }

    /** Opening the World tab: what this player may see. */
    /** What the player's phone was last told about admin rights. */
    private static final Map<UUID, Boolean> INFO_ADMIN = new java.util.concurrent.ConcurrentHashMap<>();

    public static void sendInfo(ServerPlayer p) {
        boolean admin = isAdmin(p);
        INFO_ADMIN.put(p.getUUID(), admin);
        List<String> dims = new ArrayList<>();
        for (ServerLevel l : p.level().getServer().getAllLevels()) {
            String d = l.dimension().identifier().toString();
            if (admin || dimAllowed(d)) dims.add(d);
        }
        ServerPlayNetworking.send(p, new S2C.WorldMapInfo(cfg().worldMapEnabled || admin, admin, cfg().worldMapRadius, dims,
                cfg().worldMapStructureRadius, cfg().worldMapPlayerStructures));
    }

    /** Stops a player's open requests (they closed the map). */
    public static void cancel(UUID id) {
        GENERATION.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
        AtomicInteger p = PENDING.get(id);
        if (p != null) p.set(0);
    }

    /** What part of a tile the player may see: their circle now, plus explored cells. Null = everything (admin). */
    private record Mask(double cx, double cz, int radius, Map<Long, long[]> explored) {
        boolean visible(int bx, int bz) {
            double dx = bx - cx, dz = bz - cz;
            if (dx * dx + dz * dz <= (double) radius * radius) return true;
            return explored != null && Explored.explored(explored, bx, bz);
        }

        boolean anyVisible(int x0, int z0, int span) {
            double nx = Math.max(x0, Math.min(cx, x0 + span)), nz = Math.max(z0, Math.min(cz, z0 + span));
            if ((nx - cx) * (nx - cx) + (nz - cz) * (nz - cz) <= (double) radius * radius) return true;
            if (explored == null || explored.isEmpty()) return false;
            for (int z = z0; z < z0 + span; z += Explored.CELL)
                for (int x = x0; x < x0 + span; x += Explored.CELL)
                    if (Explored.explored(explored, x, z)) return true;
            return false;
        }
    }

    public static void request(ServerPlayer p, String dim, int zoom, List<Long> coords) {
        UUID id = p.getUUID();
        if (coords.isEmpty()) {
            cancel(id);
            return;
        }
        if (executor == null) return;
        boolean admin = isAdmin(p);
        if (!cfg().worldMapEnabled && !admin) return;
        ServerLevel level;
        if (admin) {
            Identifier rl = Identifier.tryParse(dim);
            level = rl == null ? null : p.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, rl));
        } else {
            level = p.level();
            if (!level.dimension().identifier().toString().equals(dim) || !dimAllowed(dim)) return; // only where you are
        }
        if (level == null) return;
        zoom = Math.max(0, Math.min(Tile.MAX_ZOOM, zoom));
        int span = Tile.span(zoom), bpp = Tile.blocksPerPixel(zoom);
        Mask mask = admin ? null : new Mask(p.getX(), p.getZ(), cfg().worldMapRadius,
                cfg().worldMapRememberExplored ? Explored.snapshot(id, dim) : null);
        int gen = GENERATION.computeIfAbsent(id, k -> new AtomicInteger()).get();
        AtomicInteger pending = PENDING.computeIfAbsent(id, k -> new AtomicInteger());
        int max = Math.max(4, cfg().worldMapMaxQueuePerPlayer);
        final int z = zoom;
        for (int i = 0; i < Math.min(MAX_PER_REQUEST, coords.size()); i++) {
            if (pending.get() >= max) break;
            long c = coords.get(i);
            int tx = (int) (c >> 32), tz = (int) c;
            if (mask != null && !mask.anyVisible(tx * span, tz * span, span)) continue; // nothing to see there: don't even compute it
            pending.incrementAndGet();
            executor.execute(() -> {
                try {
                    if (GENERATION.get(id).get() != gen) return; // the map was closed in the meantime
                    Tile tile = tile(level, z, tx, tz);
                    Tile out = tile;
                    boolean masked = false;
                    if (mask != null) {
                        int x0 = tx * span, z0 = tz * span;
                        out = tile.masked((px, pz) -> mask.visible(x0 + px * bpp + bpp / 2, z0 + pz * bpp + bpp / 2));
                        for (byte b : out.pixels()) if ((b & 0xFF) == Tile.UNKNOWN) { masked = true; break; }
                    }
                    S2C.WorldMapTile packet = new S2C.WorldMapTile(dim, z, tx, tz, out.palette(), out.compressedPixels(), masked);
                    level.getServer().execute(() -> {
                        ServerPlayer now = level.getServer().getPlayerList().getPlayer(id);
                        if (now != null && GENERATION.get(id).get() == gen) ServerPlayNetworking.send(now, packet);
                    });
                } catch (Exception e) {
                    SmartphoneMod.LOGGER.warn("World map tile {} {},{} failed", dim, tx, tz, e);
                } finally {
                    pending.decrementAndGet();
                }
            });
        }
    }

    // ------------------------------------------------------------------ structures (phase B)

    /** Biggest box (blocks per side) computed for one request; zoomed out further, the map shows what it has. */
    private static final int MAX_STRUCTURE_BOX = 8192;
    private static final Map<UUID, Boolean> STRUCTURE_BUSY = new ConcurrentHashMap<>();

    /** Structures in a box: possible spots from the placement rules, minus failed ones, plus confirmed ones. */
    public static void structures(ServerPlayer p, String dim, int x0, int z0, int x1, int z1) {
        if (executor == null) return;
        UUID id = p.getUUID();
        boolean admin = isAdmin(p);
        if (!cfg().worldMapEnabled && !admin) return;
        ServerLevel level;
        if (admin) {
            Identifier rl = Identifier.tryParse(dim);
            level = rl == null ? null : p.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, rl));
        } else {
            level = p.level();
            if (!level.dimension().identifier().toString().equals(dim) || !dimAllowed(dim)) return;
        }
        if (level == null || STRUCTURE_BUSY.putIfAbsent(id, true) != null) return; // one request at a time per player
        // keep the box within limits around its centre
        int cxm = (x0 + x1) / 2, czm = (z0 + z1) / 2, half = MAX_STRUCTURE_BOX / 2;
        int bx0 = Math.max(x0, cxm - half), bx1 = Math.min(x1, cxm + half), bz0 = Math.max(z0, czm - half), bz1 = Math.min(z1, czm + half);
        Mask mask = admin ? null : new Mask(p.getX(), p.getZ(), cfg().worldMapStructureRadius,
                cfg().worldMapRememberExplored ? Explored.snapshot(id, dim, true) : null);
        if (mask != null) { // players: nothing beyond their range or what they explored
            if (!mask.anyVisible(bx0, bz0, Math.max(bx1 - bx0, bz1 - bz0))) {
                STRUCTURE_BUSY.remove(id);
                ServerPlayNetworking.send(p, new S2C.WorldMapStructures(dim, x0, z0, x1, z1, List.of()));
                return;
            }
        }
        List<String> allowedTypes = admin ? null : List.copyOf(cfg().worldMapPlayerStructures);
        boolean endCities = cfg().worldMapShowUnconfirmedEndCities;
        final int fx0 = bx0, fz0 = bz0, fx1 = bx1, fz1 = bz1;
        executor.execute(() -> {
            try {
                var found = StructureFinder.find(level, fx0, fz0, fx1, fz1);
                Map<String, Integer> known = StructureStatus.query(dim, fx0 >> 4, fz0 >> 4, fx1 >> 4, fz1 >> 4);
                List<S2C.StructureEntry> out = new ArrayList<>();
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (var c : found) {
                    if (known.get("set:" + c.set() + "|" + c.chunkX() + "|" + c.chunkZ()) != null) continue; // the game dropped it
                    int status = known.getOrDefault(c.type() + "|" + c.chunkX() + "|" + c.chunkZ(), StructureStatus.POSSIBLE);
                    if (status == StructureStatus.POSSIBLE && c.type().endsWith("end_city") && !endCities) continue;
                    if (!visible(mask, allowedTypes, c.type(), c.chunkX(), c.chunkZ())) continue;
                    seen.add(c.type() + "|" + c.chunkX() + "|" + c.chunkZ());
                    out.add(new S2C.StructureEntry(c.type(), c.chunkX() * 16 + 8, c.chunkZ() * 16 + 8, status));
                }
                // confirmed structures the rules didn't predict (other placement types, mods)
                for (String[] k : StructureStatus.confirmedOnly(known)) {
                    if (seen.contains(k[0] + "|" + k[1] + "|" + k[2])) continue;
                    int cx = Integer.parseInt(k[1]), cz = Integer.parseInt(k[2]);
                    if (!visible(mask, allowedTypes, k[0], cx, cz)) continue;
                    out.add(new S2C.StructureEntry(k[0], cx * 16 + 8, cz * 16 + 8, StructureStatus.CONFIRMED));
                }
                S2C.WorldMapStructures packet = new S2C.WorldMapStructures(dim, fx0, fz0, fx1, fz1, out);
                level.getServer().execute(() -> {
                    ServerPlayer now = level.getServer().getPlayerList().getPlayer(id);
                    if (now != null) ServerPlayNetworking.send(now, packet);
                });
            } catch (Exception e) {
                SmartphoneMod.LOGGER.warn("World map structures failed", e);
            } finally {
                STRUCTURE_BUSY.remove(id);
            }
        });
    }

    private static boolean visible(Mask mask, List<String> types, String type, int cx, int cz) {
        if (StructureTypes.ignored(type)) return false;
        if (types != null && !StructureTypes.allowed(types, type)) return false;
        return mask == null || mask.visible(cx * 16 + 8, cz * 16 + 8);
    }

    /** Admin: show or hide a structure family for players (saved in the config). */
    public static void toggleType(ServerPlayer p, String family, boolean visible) {
        if (!isAdmin(p)) return;
        setPlayerType(family, visible);
    }

    public static void setPlayerType(String family, boolean visible) {
        List<String> list = new ArrayList<>(cfg().worldMapPlayerStructures);
        if (family.equals("*")) {
            list.clear();
            if (visible) list.add("*");
        } else if (visible) {
            if (!list.contains("*") && !list.contains(family)) list.add(family);
        } else {
            if (list.contains("*")) { // "all" becomes "all except this one"
                list.clear();
                for (String f : StructureTypes.knownFamilies()) if (!f.equals(family)) list.add(f);
            }
            list.remove(family);
        }
        cfg().worldMapPlayerStructures = list;
        SmartphoneConfig.save();
        // everyone with the map open gets the new list (their phone then fetches structures again)
        var server = nl.smartphonemod.server.PhoneServer.server();
        if (server != null) for (UUID id : INFO_ADMIN.keySet()) {
            ServerPlayer pl = server.getPlayerList().getPlayer(id);
            if (pl != null) sendInfo(pl);
        }
    }

    private static ServerLevel levelOf(ServerPlayer p, String dim) {
        Identifier rl = Identifier.tryParse(dim);
        return rl == null ? null : p.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, rl));
    }

    /** A waypoint from the world map: only at a spot the player may see on the map (admins: any dimension). */
    public static void waypoint(ServerPlayer p, String name, String dim, int x, int z) {
        boolean admin = isAdmin(p);
        ServerLevel level = admin ? levelOf(p, dim) : p.level();
        if (level == null) return;
        if (!admin) {
            String here = level.dimension().identifier().toString();
            if (!here.equals(dim)) return;
            Mask m = new Mask(p.getX(), p.getZ(), cfg().worldMapRadius, cfg().worldMapRememberExplored ? Explored.snapshot(p.getUUID(), here) : null);
            if (!m.visible(x, z)) return;
        }
        int y = level.hasChunk(x >> 4, z >> 4)
                ? level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) : level.getSeaLevel();
        nl.smartphonemod.server.GpsService.saveWaypointAt(p, name, level.dimension().identifier().toString(), x, y, z);
    }

    /** Admin: shift-click on the map. Loads the chunk, finds solid ground (also under the nether roof) and teleports. */
    public static void teleport(ServerPlayer p, String dim, int x, int z) {
        if (!isAdmin(p)) return;
        ServerLevel level = levelOf(p, dim);
        if (level == null) return;
        UUID id = p.getUUID();
        level.getChunkSource().getChunkFuture(x >> 4, z >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, true)
                .thenAcceptAsync(r -> {
                    ServerPlayer now = level.getServer().getPlayerList().getPlayer(id);
                    if (now == null) return;
                    Integer y = safeY(level, x, z);
                    if (y == null) {
                        now.sendSystemMessage(net.minecraft.network.chat.Component.translatable("smartphone.worldmap.no_ground"));
                        return;
                    }
                    now.teleportTo(level, x + 0.5, y, z + 0.5, java.util.Set.of(), now.getYRot(), now.getXRot(), false);
                }, level.getServer());
    }

    private static Integer safeY(ServerLevel level, int x, int z) {
        var pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        int min = level.getMinY();
        if (level.dimensionType().hasCeiling()) { // nether: two blocks of air on something solid, below the roof
            int top = Math.min(level.getMaxY() - 1, level.getLogicalHeight() - 2);
            for (int y = top; y > min + 1; y--) {
                pos.set(x, y, z);
                if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()) {
                    var below = level.getBlockState(pos.below());
                    if (below.isSolid() && below.getFluidState().isEmpty()) return y;
                }
            }
            return null;
        }
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return y <= min ? null : y;
    }

    /** Admin "Check": generate the chunk up to its structure starts and record what is really there, then resend that area. */
    public static void check(ServerPlayer p, String dim, int x, int z) {
        if (!isAdmin(p)) return;
        ServerLevel level = levelOf(p, dim);
        if (level == null) return;
        UUID id = p.getUUID();
        level.getChunkSource().getChunkFuture(x >> 4, z >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS, true)
                .thenAcceptAsync(r -> {
                    var chunk = r.orElse(null);
                    if (chunk == null) return;
                    StructureStatus.inspect(level, chunk);
                    ServerPlayer now = level.getServer().getPlayerList().getPlayer(id);
                    if (now != null) structures(now, dim, x - 64, z - 64, x + 64, z + 64);
                }, level.getServer());
    }

    // ------------------------------------------------------------------ pregen (phase C)

    private static final class Pregen {
        final ServerLevel level;
        final List<int[]> todo = new ArrayList<>(); // zoom, tx, tz
        final AtomicInteger done = new AtomicInteger(), running = new AtomicInteger();
        int next, lastReported;
        long lastReportAt;
        final UUID by;
        volatile boolean stopped;

        Pregen(ServerLevel level, int cx, int cz, int radius, UUID by) {
            this.level = level;
            this.by = by;
            for (int zoom = Tile.MAX_ZOOM; zoom >= 0; zoom--) { // coarse first: the overview is there quickly
                int span = Tile.span(zoom);
                int t0x = Math.floorDiv(cx - radius, span), t1x = Math.floorDiv(cx + radius, span);
                int t0z = Math.floorDiv(cz - radius, span), t1z = Math.floorDiv(cz + radius, span);
                List<int[]> level0 = new ArrayList<>();
                for (int tz = t0z; tz <= t1z; tz++)
                    for (int tx = t0x; tx <= t1x; tx++) {
                        double dx = (tx + 0.5) * span - cx, dz = (tz + 0.5) * span - cz;
                        if (Math.hypot(dx, dz) <= radius + span * 0.71) level0.add(new int[]{zoom, tx, tz, (int) Math.hypot(dx, dz)});
                    }
                level0.sort(Comparator.comparingInt(a -> a[3])); // from the centre outwards
                todo.addAll(level0);
            }
        }
    }

    private static volatile Pregen pregen;

    /** Starts computing all tiles in a circle (all zoom levels). Returns the number of tiles, or -1 when one is running. */
    public static int startPregen(ServerLevel level, int cx, int cz, int radius, UUID by) {
        if (executor == null || (pregen != null && !pregen.stopped)) return -1;
        Pregen pg = new Pregen(level, cx, cz, radius, by);
        pregen = pg;
        return pg.todo.size();
    }

    public static boolean stopPregen() {
        Pregen pg = pregen;
        if (pg == null || pg.stopped) return false;
        pg.stopped = true;
        return true;
    }

    public static String pregenStatus() {
        Pregen pg = pregen;
        if (pg == null) return "no pregen";
        return String.format(java.util.Locale.ROOT, "pregen %s: %d/%d tiles (%d%%)%s", dimensionOf(pg.level), pg.done.get(), pg.todo.size(),
                pg.todo.isEmpty() ? 100 : pg.done.get() * 100 / pg.todo.size(), pg.stopped ? (pg.done.get() >= pg.todo.size() ? ", done" : ", stopped") : "");
    }

    /** Every tick: keep a few pregen tiles going, but only while players' own requests aren't waiting. */
    private static void pregenTick(MinecraftServer server) {
        Pregen pg = pregen;
        if (pg == null || pg.stopped || executor == null) return;
        int max = Math.max(1, executor.getCorePoolSize());
        while (pg.running.get() < max && executor.getQueue().size() < 2 && pg.next < pg.todo.size()) {
            int[] t = pg.todo.get(pg.next++);
            pg.running.incrementAndGet();
            executor.execute(() -> {
                try {
                    if (!pg.stopped) tile(pg.level, t[0], t[1], t[2]);
                } catch (Exception e) {
                    SmartphoneMod.LOGGER.warn("Pregen tile failed", e);
                } finally {
                    pg.done.incrementAndGet();
                    pg.running.decrementAndGet();
                }
            });
        }
        int pct = pg.todo.isEmpty() ? 100 : pg.done.get() * 100 / pg.todo.size();
        boolean finished = pg.done.get() >= pg.todo.size();
        long now = System.currentTimeMillis();
        if (finished || (pct >= pg.lastReported + 10 && now - pg.lastReportAt > 5000)) { // at most every 5 s
            pg.lastReported = pct - pct % 10;
            pg.lastReportAt = now;
            ServerPlayer who = pg.by == null ? null : server.getPlayerList().getPlayer(pg.by);
            String msg = "World map " + pregenStatus();
            if (who != null) who.sendSystemMessage(net.minecraft.network.chat.Component.literal(msg).withStyle(net.minecraft.ChatFormatting.GRAY));
            else SmartphoneMod.LOGGER.info(msg);
            if (finished) pg.stopped = true;
        }
    }

    /** A tile from the disk cache, or computed now (only once, even when several players ask for it). */
    static Tile tile(ServerLevel level, int zoom, int tx, int tz) throws Exception {
        Path file = cacheFile(level, zoom, tx, tz);
        if (Files.exists(file)) {
            try {
                Tile t = Tile.fromBytes(Files.readAllBytes(file));
                FROM_CACHE.incrementAndGet();
                return t;
            } catch (Exception e) {
                Files.deleteIfExists(file); // broken file: compute again
            }
        }
        String key = file.toString();
        CompletableFuture<Tile> mine = new CompletableFuture<>();
        CompletableFuture<Tile> running = IN_FLIGHT.putIfAbsent(key, mine);
        if (running != null) return running.get();
        try {
            long t0 = System.nanoTime();
            Tile t = TileGenerator.generate(level, zoom, tx, tz);
            MADE_NS.addAndGet(System.nanoTime() - t0);
            MADE.incrementAndGet();
            byte[] bytes = t.toBytes();
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            if (CACHE_BYTES.addAndGet(bytes.length) > cfg().worldMapCacheMaxMB * 1024L * 1024L) evict();
            mine.complete(t);
            return t;
        } catch (Exception e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            IN_FLIGHT.remove(key);
        }
    }

    private static Path cacheFile(ServerLevel level, int zoom, int tx, int tz) {
        String dim = level.dimension().identifier().toString();
        String fp = FINGERPRINTS.computeIfAbsent(dim, d -> fingerprint(level));
        return cacheRoot.resolve(dim.replace(':', '_')).resolve(fp).resolve("z" + zoom).resolve(tx + "_" + tz + ".bin");
    }

    /**
     * Folder name for this world's cache: a hash of the seed, the Minecraft version, the generator and the biomes it
     * can make (worldgen mods/datapacks). When any of that changes the cache starts over by itself. Only the hash is
     * stored, never the seed.
     */
    private static String fingerprint(ServerLevel level) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            var gen = level.getChunkSource().getGenerator();
            md.update(Long.toString(level.getSeed()).getBytes(StandardCharsets.UTF_8));
            md.update(SharedConstants.getCurrentVersion().name().getBytes(StandardCharsets.UTF_8));
            md.update(gen.getClass().getName().getBytes(StandardCharsets.UTF_8));
            gen.getBiomeSource().possibleBiomes().stream()
                    .map(h -> h.unwrapKey().map(k -> k.identifier().toString()).orElse("?")).sorted()
                    .forEach(s -> md.update(s.getBytes(StandardCharsets.UTF_8)));
            md.update((byte) 1); // tile format / height method version
            return HexFormat.of().formatHex(md.digest(), 0, 8);
        } catch (Exception e) {
            return "default";
        }
    }

    private static void measureCache() {
        if (cacheRoot == null || !Files.isDirectory(cacheRoot)) return;
        try (Stream<Path> files = Files.walk(cacheRoot)) {
            CACHE_BYTES.set(files.filter(Files::isRegularFile).mapToLong(f -> f.toFile().length()).sum());
        } catch (Exception ignored) {}
    }

    /** Cache over its limit: remove the oldest tiles until it is at 90%. */
    private static void evict() {
        if (!EVICTING.compareAndSet(false, true)) return;
        try (Stream<Path> files = Files.walk(cacheRoot)) {
            long limit = cfg().worldMapCacheMaxMB * 1024L * 1024L * 9 / 10;
            List<Path> all = files.filter(f -> f.toString().endsWith(".bin")).sorted(Comparator.comparingLong(f -> f.toFile().lastModified())).toList();
            for (Path f : all) {
                if (CACHE_BYTES.get() <= limit) break;
                long len = f.toFile().length();
                if (Files.deleteIfExists(f)) CACHE_BYTES.addAndGet(-len);
            }
        } catch (Exception e) {
            SmartphoneMod.LOGGER.warn("World map cache cleanup failed", e);
        } finally {
            EVICTING.set(false);
        }
    }

    /** Deletes the cache (one dimension, or all). Returns the number of files removed. */
    public static int clearCache(String dim) {
        if (cacheRoot == null || !Files.isDirectory(cacheRoot)) return 0;
        Path root = dim == null ? cacheRoot : cacheRoot.resolve(dim.replace(':', '_'));
        int[] n = {0};
        try (Stream<Path> files = Files.walk(root)) {
            files.sorted(Comparator.reverseOrder()).forEach(f -> {
                try {
                    if (Files.isRegularFile(f)) n[0]++;
                    Files.deleteIfExists(f);
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
        measureCache();
        return n[0];
    }

    /** For /phone perf and /phone worldmap info. */
    public static String stats() {
        long made = MADE.get();
        double avg = made == 0 ? 0 : MADE_NS.get() / 1e6 / made;
        int queued = executor == null ? 0 : executor.getQueue().size() + executor.getActiveCount();
        return String.format(java.util.Locale.ROOT, "%d tiles computed (avg %.1f ms), %d from cache, queue %d, cache %.1f MB",
                made, avg, FROM_CACHE.get(), queued, CACHE_BYTES.get() / 1048576.0);
    }

    public static String dimensionOf(Level level) {
        return level.dimension().identifier().toString();
    }
}
