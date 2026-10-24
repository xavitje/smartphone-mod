package nl.smartphonemod.server;

import net.minecraft.server.MinecraftServer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Cheap timing of the mod's own work per server tick, shown with {@code /phone perf}. Two System.nanoTime() calls per
 * timed section; results are kept for a rolling window of 30 seconds.
 */
public final class Perf {
    private Perf() {}

    public static final int WINDOW_TICKS = 600;

    private static final class Stat {
        long ns, max, calls;
        long lastNs, lastMax, lastCalls;
    }

    private static final Map<String, Stat> STATS = new LinkedHashMap<>();
    private static int ticks, lastTicks;

    /** Wraps a tick handler so its time is counted under {@code name}. */
    public static Consumer<MinecraftServer> timed(String name, Consumer<MinecraftServer> handler) {
        return server -> {
            long t0 = System.nanoTime();
            try {
                handler.accept(server);
            } finally {
                add(name, System.nanoTime() - t0);
            }
        };
    }

    public static void add(String name, long ns) {
        Stat s = STATS.computeIfAbsent(name, k -> new Stat());
        s.ns += ns;
        s.calls++;
        if (ns > s.max) s.max = ns;
    }

    /** Called once per tick (start of tick). */
    public static void tick() {
        if (++ticks < WINDOW_TICKS) return;
        for (Stat s : STATS.values()) {
            s.lastNs = s.ns; s.lastMax = s.max; s.lastCalls = s.calls;
            s.ns = 0; s.max = 0; s.calls = 0;
        }
        lastTicks = ticks;
        ticks = 0;
    }

    public record Line(String name, double avgMsPerTick, double peakMs, long calls) {}

    /** The last full window (or the current one if none finished yet). */
    public static java.util.List<Line> report() {
        boolean full = lastTicks > 0;
        int n = Math.max(1, full ? lastTicks : ticks);
        java.util.List<Line> out = new java.util.ArrayList<>();
        STATS.forEach((k, s) -> out.add(new Line(k, (full ? s.lastNs : s.ns) / 1e6 / n, (full ? s.lastMax : s.max) / 1e6, full ? s.lastCalls : s.calls)));
        return out;
    }

    public static int windowSeconds() {
        return Math.max(1, (lastTicks > 0 ? lastTicks : ticks) / 20);
    }
}
