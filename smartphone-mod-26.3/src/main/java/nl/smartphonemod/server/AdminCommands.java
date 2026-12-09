package nl.smartphonemod.server;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * /phone admin commands (permission level 2):
 * balance, give, take, set, log, export, suspicious.
 */
public final class AdminCommands {
    private static final SimpleDateFormat TIME = new SimpleDateFormat("dd-MM-yyyy HH:mm");

    private AdminCommands() {}

    private static final com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> PLAYERS =
            net.minecraft.commands.suggestions.SuggestionProviders.serverOnly((server, ctx, builder) -> net.minecraft.commands.suggestions.SuggestionContext.suggest(server.getPlayerNames(), builder));

    private static int backup(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!ready(source)) return 0;
        BackupService.backup().whenComplete((file, error) -> {
            if (error != null) fail(source, Component.literal("Backup failed: " + error.getMessage()));
            else reply(source, Component.translatable("smartphone.admin.backup_done", file.toString()));
        });
        return 1;
    }

    /** What the mod itself costs per server tick, over the last 30 seconds. */
    private static int perf(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        var server = source.getServer();
        double mspt = server.getAverageTickTimeNanos() / 1e6;
        double tps = Math.min(20.0, 1000.0 / Math.max(50.0, mspt));
        net.minecraft.ChatFormatting tickColor = mspt < 35 ? net.minecraft.ChatFormatting.GREEN : mspt < 50 ? net.minecraft.ChatFormatting.YELLOW : net.minecraft.ChatFormatting.RED;
        reply(source, Component.literal("Smartphone Plus · performance (last " + Perf.windowSeconds() + " s)").withStyle(net.minecraft.ChatFormatting.GOLD));
        reply(source, Component.literal(String.format(java.util.Locale.ROOT, "Server: %.1f ms/tick · %.1f TPS (budget 50 ms)", mspt, tps)).withStyle(tickColor));
        double total = 0;
        for (Perf.Line l : Perf.report()) {
            boolean perTick = !l.name().contains(".scan");
            if (perTick) total += l.avgMsPerTick();
            String line = perTick
                    ? String.format(java.util.Locale.ROOT, "  %-14s %.3f ms/tick  (peak %.2f ms)", l.name(), l.avgMsPerTick(), l.peakMs())
                    : String.format(java.util.Locale.ROOT, "  %-14s %d× , peak %.2f ms", l.name(), l.calls(), l.peakMs());
            reply(source, Component.literal(line).withStyle(l.peakMs() > 10 ? net.minecraft.ChatFormatting.YELLOW : net.minecraft.ChatFormatting.GRAY));
        }
        reply(source, Component.literal(String.format(java.util.Locale.ROOT, "  Mod total: %.3f ms/tick (%.1f%% of the budget)", total, total / 50 * 100))
                .withStyle(net.minecraft.ChatFormatting.WHITE));
        int[] cams = nl.smartphonemod.cctv.CctvRecorder.counts();
        reply(source, Component.literal("  Cameras: " + cams[0] + " (" + cams[1] + " always on, " + cams[2] + " recording now) · Parkour: "
                + nl.smartphonemod.parkour.ParkourService.runCount() + " run(s) on " + nl.smartphonemod.parkour.ParkourService.courseCount() + " course(s)")
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        reply(source, Component.literal("  World map: " + nl.smartphonemod.worldmap.WorldMapService.stats()).withStyle(net.minecraft.ChatFormatting.GRAY));
        return 1;
    }

    private static int clearMapCache(CommandSourceStack source, String dim) {
        int n = nl.smartphonemod.worldmap.WorldMapService.clearCache(dim);
        reply(source, Component.literal("World map cache: " + n + " tile(s) removed" + (dim == null ? "" : " (" + dim + ")")));
        return 1;
    }

    private static int setType(CommandSourceStack source, String type, boolean on) {
        nl.smartphonemod.worldmap.WorldMapService.setPlayerType(type, on);
        reply(source, Component.literal("Players now see: " + String.join(", ", nl.smartphonemod.config.SmartphoneConfig.get().worldMapPlayerStructures)));
        return 1;
    }

    private static int forgetMap(CommandSourceStack source, String name) {
        net.minecraft.server.level.ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(name);
        if (target == null) {
            fail(source, Component.literal("Player must be online: " + name));
            return 0;
        }
        nl.smartphonemod.worldmap.Explored.forget(target.getUUID(), null);
        reply(source, Component.literal("Explored map area of " + name + " forgotten."));
        return 1;
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("phone")
                .requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("balance")
                        .then(Commands.argument("player", StringArgument.word()).suggests(PLAYERS)
                                .executes(ctx -> balance(ctx, StringArgument.getString(ctx, "player")))))
                .then(Commands.literal("give").then(amountArgs("give")))
                .then(Commands.literal("take").then(amountArgs("take")))
                .then(Commands.literal("set").then(amountArgs("set")))
                .then(Commands.literal("log")
                        .executes(ctx -> log(ctx, null, 15))
                        .then(Commands.argument("player", StringArgument.word()).suggests(PLAYERS)
                                .executes(ctx -> log(ctx, StringArgument.getString(ctx, "player"), 15))
                                .then(Commands.argument("limit", IntegerArgument.integer(1, 100))
                                        .executes(ctx -> log(ctx, StringArgument.getString(ctx, "player"),
                                                IntegerArgument.getInteger(ctx, "limit"))))))
                .then(Commands.literal("export").executes(AdminCommands::export))
                .then(Commands.literal("suspicious").executes(AdminCommands::suspicious))
                .then(Commands.literal("backup").executes(AdminCommands::backup))
                .then(Commands.literal("perf").executes(AdminCommands::perf))
                .then(Commands.literal("worldmap")
                        .then(Commands.literal("info").executes(ctx -> {
                            reply(ctx.getSource(), Component.literal("World map: " + nl.smartphonemod.worldmap.WorldMapService.stats()));
                            return 1;
                        }))
                        .then(Commands.literal("clearcache")
                                .executes(ctx -> clearMapCache(ctx.getSource(), null))
                                .then(Commands.argument("dimension", net.minecraft.commands.arguments.DimensionArgument.dimension())
                                        .executes(ctx -> clearMapCache(ctx.getSource(),
                                                net.minecraft.commands.arguments.DimensionArgument.getDimension(ctx, "dimension").dimension().identifier().toString()))))
                        .then(Commands.literal("types")
                                .executes(ctx -> {
                                    reply(ctx.getSource(), Component.literal("Structure types players see: " + String.join(", ",
                                            nl.smartphonemod.config.SmartphoneConfig.get().worldMapPlayerStructures)));
                                    reply(ctx.getSource(), Component.literal("Known: " + String.join(", ", nl.smartphonemod.worldmap.StructureTypes.knownFamilies())));
                                    return 1;
                                })
                                .then(Commands.argument("type", StringArgument.string())
                                        .suggests(net.minecraft.commands.suggestions.SuggestionProviders.serverOnly((server, c, b) -> {
                                            b.suggest("*");
                                            nl.smartphonemod.worldmap.StructureTypes.knownFamilies().forEach(b::suggest);
                                            return b.buildFuture();
                                        }))
                                        .then(Commands.literal("on").executes(ctx -> setType(ctx.getSource(), StringArgument.getString(ctx, "type"), true)))
                                        .then(Commands.literal("off").executes(ctx -> setType(ctx.getSource(), StringArgument.getString(ctx, "type"), false)))))
                        .then(Commands.literal("pregen")
                                .executes(ctx -> {
                                    reply(ctx.getSource(), Component.literal("World map " + nl.smartphonemod.worldmap.WorldMapService.pregenStatus()));
                                    return 1;
                                })
                                .then(Commands.literal("stop").executes(ctx -> {
                                    boolean ok = nl.smartphonemod.worldmap.WorldMapService.stopPregen();
                                    reply(ctx.getSource(), Component.literal(ok ? "Pregen stopped." : "No pregen running."));
                                    return ok ? 1 : 0;
                                }))
                                .then(Commands.argument("radius", net.minecraft.commands.arguments.IntegerArgument.integer(256, 32768))
                                        .executes(ctx -> pregen(ctx.getSource(), net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "radius"), null))
                                        .then(Commands.argument("dimension", net.minecraft.commands.arguments.DimensionArgument.dimension())
                                                .executes(ctx -> pregen(ctx.getSource(), net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "radius"),
                                                        net.minecraft.commands.arguments.DimensionArgument.getDimension(ctx, "dimension"))))))
                        .then(Commands.literal("forget").then(Commands.argument("player", StringArgument.word()).suggests(PLAYERS)
                                .executes(ctx -> forgetMap(ctx.getSource(), StringArgument.getString(ctx, "player")))))));
    }

    /** Pregen around the player who runs it (or 0,0 from the console), in their dimension unless one is given. */
    private static int pregen(CommandSourceStack source, int radius, net.minecraft.server.level.ServerLevel dim) {
        var level = dim != null ? dim : source.getLevel();
        boolean here = dim == null || dim == source.getLevel();
        int cx = here ? (int) source.getPosition().x : 0, cz = here ? (int) source.getPosition().z : 0;
        var who = source.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp ? sp.getUUID() : null;
        int n = nl.smartphonemod.worldmap.WorldMapService.startPregen(level, cx, cz, radius, who);
        if (n < 0) {
            fail(source, Component.literal("A pregen is already running (/phone worldmap pregen stop)."));
            return 0;
        }
        reply(source, Component.literal("Pregen started: " + n + " tiles within " + radius + " blocks of " + cx + ", " + cz + " in "
                + level.dimension().identifier() + ". Progress: /phone worldmap pregen"));
        return 1;
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> amountArgs(String action) {
        return Commands.argument("player", StringArgument.word()).suggests(PLAYERS)
                .then(Commands.argument("amount", LongArgument.longArg(0, 1_000_000_000L))
                        .executes(ctx -> adjust(ctx, action, StringArgument.getString(ctx, "player"),
                                LongArgument.getLong(ctx, "amount"))));
    }

    private static boolean ready(CommandSourceStack source) {
        if (PhoneServer.isRunning()) return true;
        source.sendFailure(Component.translatable("smartphone.error.offline"));
        return false;
    }

    private static void reply(CommandSourceStack source, Component message) {
        source.getServer().execute(() -> source.sendSuccess(() -> message, false));
    }

    private static void fail(CommandSourceStack source, Component message) {
        source.getServer().execute(() -> source.sendFailure(message));
    }

    // ---------------------------------------------------------------- balance & adjustments

    private static int balance(CommandContext<CommandSourceStack> ctx, String name) {
        CommandSourceStack source = ctx.getSource();
        if (!ready(source)) return 0;
        PhoneServer.db().submit(c -> {
            UUID uuid = PhoneDatabase.uuidByName(c, name);
            return uuid == null ? null : PhoneDatabase.balanceSync(c, uuid);
        }).whenComplete((balance, error) -> {
            if (error != null || balance == null) fail(source, Component.translatable("smartphone.admin.unknown", name));
            else reply(source, Component.translatable("smartphone.admin.balance", name, balance));
        });
        return 1;
    }

    private static int adjust(CommandContext<CommandSourceStack> ctx, String action, String name, long amount) {
        CommandSourceStack source = ctx.getSource();
        if (!ready(source)) return 0;
        String admin = source.getTextName();
        PhoneServer.db().transaction(tx -> {
            UUID uuid = PhoneDatabase.uuidByName(tx, name);
            if (uuid == null) return null;
            long before = PhoneDatabase.balanceSync(tx, uuid);
            long target = switch (action) {
                case "give" -> Math.addExact(before, amount);
                case "take" -> Math.max(0, before - amount);
                default -> amount;
            };
            long diff = target - before;
            if (diff > 0) {
                PhoneDatabase.credit(tx, uuid, diff);
                PhoneDatabase.log(tx, "ADMIN", null, uuid, diff, 0, "by " + admin);
            } else if (diff < 0) {
                if (!PhoneDatabase.debit(tx, uuid, -diff)) throw new SQLException("Balance changed");
                PhoneDatabase.log(tx, "ADMIN", uuid, null, -diff, 0, "by " + admin);
            }
            return new long[]{before, target};
        }).whenComplete((result, error) -> {
            if (error != null || result == null) {
                fail(source, Component.translatable("smartphone.admin.unknown", name));
                return;
            }
            reply(source, Component.translatable("smartphone.admin.adjusted", name, result[0], result[1]));
        });
        return 1;
    }

    // ---------------------------------------------------------------- log & export

    private record LogRow(long id, String type, String from, String to, long amount, long fee, String memo, long ts) {
        String line() {
            return "#" + id + " " + TIME.format(new Date(ts)) + " " + type + " " + (from == null ? "-" : from)
                    + " -> " + (to == null ? "-" : to) + " " + amount + (fee > 0 ? " (+" + fee + " fee)" : "")
                    + (memo.isEmpty() ? "" : " \"" + memo + "\"");
        }
    }

    private static List<LogRow> rows(Connection c, UUID filter, int limit, long sinceTs) throws SQLException {
        List<LogRow> out = new ArrayList<>();
        String sql = """
                SELECT t.id, t.type, fa.name, ta.name, t.amount, t.fee, t.memo, t.ts FROM transactions t
                LEFT JOIN accounts fa ON fa.uuid = t.from_uuid
                LEFT JOIN accounts ta ON ta.uuid = t.to_uuid
                WHERE t.ts >= ?1 AND (?2 IS NULL OR t.from_uuid = ?2 OR t.to_uuid = ?2)
                ORDER BY t.id DESC LIMIT ?3""";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, sinceTs);
            ps.setString(2, filter == null ? null : filter.toString());
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new LogRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getLong(5), rs.getLong(6), rs.getString(7), rs.getLong(8)));
                }
            }
        }
        return out;
    }

    private static int log(CommandContext<CommandSourceStack> ctx, String name, int limit) {
        CommandSourceStack source = ctx.getSource();
        if (!ready(source)) return 0;
        PhoneServer.db().submit(c -> {
            UUID filter = null;
            if (name != null) {
                filter = PhoneDatabase.uuidByName(c, name);
                if (filter == null) return null;
            }
            return rows(c, filter, limit, 0);
        }).whenComplete((rows, error) -> {
            if (error != null || rows == null) {
                fail(source, Component.translatable("smartphone.admin.unknown", String.valueOf(name)));
                return;
            }
            reply(source, Component.translatable("smartphone.admin.log_header", rows.size()).withStyle(ChatFormatting.GOLD));
            for (LogRow r : rows) reply(source, Component.literal(r.line()).withStyle(ChatFormatting.GRAY));
        });
        return 1;
    }

    private static int export(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!ready(source)) return 0;
        Path dir = source.getServer().getWorldPath(LevelResource.ROOT).resolve("smartphone");
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        Path file = dir.resolve("transactions-" + stamp + ".csv");
        PhoneServer.db().submit(c -> {
            int count = 0;
            try (Writer w = Files.newBufferedWriter(file);
                 PreparedStatement ps = c.prepareStatement("""
                         SELECT t.id, t.ts, t.type, fa.name, t.from_uuid, ta.name, t.to_uuid, t.amount, t.fee, t.memo
                         FROM transactions t
                         LEFT JOIN accounts fa ON fa.uuid = t.from_uuid
                         LEFT JOIN accounts ta ON ta.uuid = t.to_uuid ORDER BY t.id""");
                 ResultSet rs = ps.executeQuery()) {
                w.write("id,time,type,from_name,from_uuid,to_name,to_uuid,amount,fee,memo\n");
                while (rs.next()) {
                    w.write(rs.getLong(1) + "," + csv(TIME.format(new Date(rs.getLong(2)))) + "," + csv(rs.getString(3)) + ","
                            + csv(rs.getString(4)) + "," + csv(rs.getString(5)) + "," + csv(rs.getString(6)) + ","
                            + csv(rs.getString(7)) + "," + rs.getLong(8) + "," + rs.getLong(9) + "," + csv(rs.getString(10)) + "\n");
                    count++;
                }
            } catch (IOException e) {
                throw new SQLException(e);
            }
            return count;
        }).whenComplete((count, error) -> {
            if (error != null) fail(source, Component.literal("Export failed: " + error.getMessage()));
            else reply(source, Component.translatable("smartphone.admin.exported", count, file.toString()));
        });
        return 1;
    }

    private static String csv(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    // ---------------------------------------------------------------- suspicious activity

    private record Suspicious(List<LogRow> large, List<String> busy) {}

    private static int suspicious(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!ready(source)) return 0;
        var cfg = PhoneServer.config();
        long dayAgo = System.currentTimeMillis() - 24L * 3600 * 1000;
        long hourAgo = System.currentTimeMillis() - 3600L * 1000;
        PhoneServer.db().submit(c -> {
            List<LogRow> large = new ArrayList<>();
            for (LogRow r : rows(c, null, 500, dayAgo)) {
                if (r.amount() >= cfg.suspiciousAmount && !r.type().equals("DEPOSIT") && !r.type().equals("WITHDRAW")) large.add(r);
            }
            List<String> busy = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT a.name, COUNT(*) FROM transactions t JOIN accounts a ON a.uuid = t.from_uuid
                    WHERE t.ts >= ? AND t.type IN ('TRANSFER','REQUEST','MARKET')
                    GROUP BY t.from_uuid HAVING COUNT(*) > ? ORDER BY 2 DESC""")) {
                ps.setLong(1, hourAgo);
                ps.setInt(2, cfg.suspiciousTransfersPerHour);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) busy.add(rs.getString(1) + ": " + rs.getInt(2));
                }
            }
            return new Suspicious(large, busy);
        }).whenComplete((s, error) -> {
            if (error != null) {
                fail(source, Component.translatable("smartphone.error.offline"));
                return;
            }
            reply(source, Component.translatable("smartphone.admin.suspicious_large", cfg.suspiciousAmount, s.large().size())
                    .withStyle(ChatFormatting.GOLD));
            for (LogRow r : s.large()) reply(source, Component.literal(r.line()).withStyle(ChatFormatting.GRAY));
            reply(source, Component.translatable("smartphone.admin.suspicious_busy", cfg.suspiciousTransfersPerHour, s.busy().size())
                    .withStyle(ChatFormatting.GOLD));
            for (String line : s.busy()) reply(source, Component.literal(line).withStyle(ChatFormatting.GRAY));
        });
        return 1;
    }
}
