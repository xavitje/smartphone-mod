package nl.smartphonemod.smarthome;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.registry.ModItems;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The phone's flashlight: while it is on and the phone is in your hand, there is real light where you point it (an
 * invisible light block in the air in front of what you look at) and a little around you. Everybody sees it. The light
 * blocks are written down every few seconds, so if the server crashes they are cleaned up at the next start.
 */
public final class Flashlight {
    private Flashlight() {}

    private static final int RANGE = 28;
    private static final Set<UUID> ON = new HashSet<>();
    /** Per player: [spot, near] light positions currently placed, and their level. */
    private static final Map<UUID, Placed> PLACED = new HashMap<>();
    private static MinecraftServer server;
    private static int tick;
    private static boolean dirty;

    private record Placed(ServerLevel level, BlockPos spot, BlockPos near) {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            server = s;
            cleanLeftovers(s);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            for (UUID u : new ArrayList<>(PLACED.keySet())) clear(u);
            ON.clear();
            save();
            server = null;
        });
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> s.execute(() -> {
            UUID u = h.getPlayer().getUUID();
            ON.remove(u);
            clear(u);
        }));
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (++tick % 2 != 0) return;
            if (!ON.isEmpty() || !PLACED.isEmpty()) {
                for (UUID u : new ArrayList<>(ON)) {
                    ServerPlayer p = s.getPlayerList().getPlayer(u);
                    if (p == null) {
                        ON.remove(u);
                        clear(u);
                    } else {
                        update(p);
                    }
                }
            }
            if (dirty && tick % 100 == 0) save();
        });
    }

    public static boolean isOn(ServerPlayer p) {
        return ON.contains(p.getUUID());
    }

    public static void set(ServerPlayer p, boolean on) {
        if (on) ON.add(p.getUUID());
        else {
            ON.remove(p.getUUID());
            clear(p.getUUID());
        }
    }

    private static boolean holding(ServerPlayer p) {
        return p.getMainHandItem().is(ModItems.SMARTPHONE) || p.getOffhandItem().is(ModItems.SMARTPHONE);
    }

    private static void update(ServerPlayer p) {
        if (!holding(p) || p.isSpectator()) {
            clear(p.getUUID());
            return;
        }
        ServerLevel level = p.level();
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1f);
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        BlockPos spot = null;
        if (hit.getType() == HitResult.Type.BLOCK) {
            // the air right in front of what you look at, stepping back along the beam if that spot isn't free
            Vec3 at = hit.getLocation();
            for (int i = 0; i < 4 && spot == null; i++) {
                BlockPos b = BlockPos.containing(at.subtract(look.scale(0.4 + i * 0.6)));
                if (free(level, b)) spot = b;
            }
        }
        BlockPos near = BlockPos.containing(eye.add(look.scale(1.2)));
        if (!free(level, near)) near = BlockPos.containing(eye);
        if (!free(level, near) || (spot != null && spot.distSqr(near) < 4)) near = null;
        Placed old = PLACED.get(p.getUUID());
        if (old != null && old.level == level && java.util.Objects.equals(old.spot, spot) && java.util.Objects.equals(old.near, near)) return;
        int spotLevel = spot == null ? 0 : (int) Math.max(9, 15 - Math.sqrt(spot.distToCenterSqr(eye)) / 4);
        // place the new ones first, then take away the old ones (no flicker)
        PLACED.remove(p.getUUID());
        if (spot != null || near != null) PLACED.put(p.getUUID(), new Placed(level, spot, near));
        if (spot != null && (old == null || !spot.equals(old.spot) || old.level != level)) place(level, spot, spotLevel);
        if (near != null && (old == null || !near.equals(old.near) || old.level != level)) place(level, near, 9);
        if (old != null) {
            if (old.spot != null && !(old.level == level && (old.spot.equals(spot) || old.spot.equals(near)))) remove(old.level, old.spot);
            if (old.near != null && !(old.level == level && (old.near.equals(spot) || old.near.equals(near)))) remove(old.level, old.near);
        }
        dirty = true;
    }

    private static boolean free(ServerLevel level, BlockPos b) {
        if (!level.isInWorldBounds(b) || !level.isLoaded(b)) return false;
        BlockState s = level.getBlockState(b);
        return s.isAir() || s.is(Blocks.LIGHT) || (s.is(Blocks.WATER) && s.getFluidState().isSource());
    }

    private static void place(ServerLevel level, BlockPos b, int light) {
        BlockState now = level.getBlockState(b);
        boolean water = now.is(Blocks.WATER) || (now.is(Blocks.LIGHT) && now.getValue(BlockStateProperties.WATERLOGGED));
        BlockState want = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, light).setValue(BlockStateProperties.WATERLOGGED, water);
        if (!now.equals(want)) level.setBlock(b, want, Block.UPDATE_CLIENTS);
    }

    private static void remove(ServerLevel level, BlockPos b) {
        if (!level.isLoaded(b)) return; // unloaded with it; cleaned up from the file at the next start if ever needed
        BlockState now = level.getBlockState(b);
        if (!now.is(Blocks.LIGHT)) return;
        if (countUses(level, b) > 0) return; // another player's flashlight uses it right now
        level.setBlock(b, now.getValue(BlockStateProperties.WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static int countUses(ServerLevel level, BlockPos b) {
        int n = 0;
        for (Placed o : PLACED.values()) if (o.level == level && (b.equals(o.spot) || b.equals(o.near))) n++;
        return n;
    }

    private static void clear(UUID u) {
        Placed old = PLACED.remove(u);
        if (old == null) return;
        if (old.spot != null) remove(old.level, old.spot);
        if (old.near != null) remove(old.level, old.near);
        dirty = true;
    }

    // ------------------------------------------------------------------ crash safety

    private static Path file(MinecraftServer s) {
        return s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("smartphone").resolve("flashlight-lights.txt");
    }

    private static void save() {
        if (server == null) return;
        dirty = false;
        List<String> lines = new ArrayList<>();
        for (Placed p : PLACED.values()) {
            String d = p.level.dimension().identifier().toString();
            if (p.spot != null) lines.add(d + " " + p.spot.getX() + " " + p.spot.getY() + " " + p.spot.getZ());
            if (p.near != null) lines.add(d + " " + p.near.getX() + " " + p.near.getY() + " " + p.near.getZ());
        }
        try {
            Path f = file(server);
            Files.createDirectories(f.getParent());
            Files.write(f, lines);
        } catch (IOException e) {
            SmartphoneMod.LOGGER.warn("Could not save the flashlight list", e);
        }
    }

    private static void cleanLeftovers(MinecraftServer s) {
        Path f = file(s);
        if (!Files.exists(f)) return;
        int n = 0;
        try {
            for (String line : Files.readAllLines(f)) {
                String[] p = line.trim().split(" ");
                if (p.length != 4) continue;
                ServerLevel level = SmartHomeService.level(p[0]);
                if (level == null) continue;
                BlockPos b = new BlockPos(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
                BlockState st = level.getBlockState(b); // loads the chunk if needed
                if (st.is(Blocks.LIGHT)) {
                    level.setBlock(b, st.getValue(BlockStateProperties.WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    n++;
                }
            }
            Files.delete(f);
        } catch (IOException | RuntimeException e) {
            SmartphoneMod.LOGGER.warn("Could not clean up flashlight lights", e);
        }
        if (n > 0) SmartphoneMod.LOGGER.info("Removed {} flashlight light(s) left from before a crash", n);
    }
}
