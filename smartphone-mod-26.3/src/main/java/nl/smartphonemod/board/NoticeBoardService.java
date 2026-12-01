package nl.smartphonemod.board;

import nl.smartphonemod.cctv.CctvPerms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Joins boards into rectangles and handles edits. Boards that touch on the same wall (same facing, same plane) form a
 * group; when the group is a full rectangle of at most {@link #MAX_W} × {@link #MAX_H} it becomes one board, otherwise
 * every block is a board of its own. Text moves along when boards join, so nothing written is lost.
 */
public final class NoticeBoardService {
    public static final int MAX_W = 8, MAX_H = 6;
    public static final String ADMIN = "smartphone.board.admin";

    private NoticeBoardService() {}

    private static NoticeBoardBlockEntity board(ServerLevel level, BlockPos pos, Direction facing) {
        var s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof NoticeBoardBlock) || s.getValue(NoticeBoardBlock.FACING) != facing) return null;
        return level.getBlockEntity(pos) instanceof NoticeBoardBlockEntity be ? be : null;
    }

    /** Recomputes the board group around {@code start}. */
    public static void regroup(ServerLevel level, BlockPos start, Direction facing) {
        Direction right = NoticeBoardBlockEntity.right(facing);
        Map<BlockPos, int[]> found = new HashMap<>(); // pos -> {i (right), j (down)}
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        if (board(level, start, facing) == null) return;
        found.put(start, new int[]{0, 0});
        todo.add(start);
        while (!todo.isEmpty() && found.size() <= 64) {
            BlockPos p = todo.poll();
            int[] ij = found.get(p);
            int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] st : steps) {
                BlockPos q = p.relative(right, st[0]).below(st[1]);
                if (found.containsKey(q) || board(level, q, facing) == null) continue;
                found.put(q, new int[]{ij[0] + st[0], ij[1] + st[1]});
                todo.add(q);
            }
        }
        int minI = Integer.MAX_VALUE, minJ = Integer.MAX_VALUE, maxI = Integer.MIN_VALUE, maxJ = Integer.MIN_VALUE;
        for (int[] ij : found.values()) {
            minI = Math.min(minI, ij[0]); maxI = Math.max(maxI, ij[0]);
            minJ = Math.min(minJ, ij[1]); maxJ = Math.max(maxJ, ij[1]);
        }
        int w = maxI - minI + 1, h = maxJ - minJ + 1;
        boolean rect = found.size() == w * h && w <= MAX_W && h <= MAX_H;
        List<NoticeBoardBlockEntity> all = new ArrayList<>();
        for (BlockPos p : found.keySet()) all.add(board(level, p, facing));
        if (!rect) { // each block on its own; whoever held text keeps it
            for (NoticeBoardBlockEntity be : all) {
                if (be.dx == 0 && be.dy == 0 && be.w == 1 && be.h == 1) continue;
                be.dx = 0; be.dy = 0; be.w = 1; be.h = 1;
                be.sync();
            }
            return;
        }
        // the new master takes over the content of the biggest old board, plus any other text
        BlockPos masterPos = start.relative(right, minI).below(minJ);
        NoticeBoardBlockEntity master = board(level, masterPos, facing);
        NoticeBoardBlockEntity primary = null;
        int best = -1;
        for (NoticeBoardBlockEntity be : all) {
            if (be.text.isBlank()) continue;
            int score = be.isMaster() ? be.w * be.h : 0;
            if (score > best) { best = score; primary = be; }
        }
        StringBuilder text = new StringBuilder(primary == null ? master.text : primary.text);
        for (NoticeBoardBlockEntity be : all) {
            if (be == primary || be.text.isBlank()) continue;
            if (be == master && primary == null) continue;
            if (!text.isEmpty()) text.append('\n');
            text.append(be.text);
        }
        if (primary != null && primary != master) {
            master.color = primary.color;
            master.locked = primary.locked;
            master.owner = primary.owner;
            master.ownerName = primary.ownerName;
            master.editor = primary.editor;
            master.edited = primary.edited;
        }
        master.text = clean(text.toString());
        for (Map.Entry<BlockPos, int[]> e : found.entrySet()) {
            NoticeBoardBlockEntity be = board(level, e.getKey(), facing);
            be.dx = e.getValue()[0] - minI;
            be.dy = e.getValue()[1] - minJ;
            be.w = w;
            be.h = h;
            if (be != master) be.text = "";
            be.sync();
        }
    }

    /** A board block is about to go: hand its text to a neighbour in the same board, then regroup what is left. */
    static void removed(ServerLevel level, NoticeBoardBlockEntity gone) {
        Direction facing = gone.facing(), right = NoticeBoardBlockEntity.right(facing);
        BlockPos pos = gone.getBlockPos();
        List<BlockPos> around = List.of(pos.relative(right), pos.relative(right.getOpposite()), pos.above(), pos.below());
        if (!gone.text.isBlank()) {
            for (BlockPos n : around) {
                NoticeBoardBlockEntity be = board(level, n, facing);
                if (be == null) continue;
                be.text = gone.text;
                be.color = gone.color;
                be.locked = gone.locked;
                be.owner = gone.owner;
                be.ownerName = gone.ownerName;
                be.editor = gone.editor;
                be.edited = gone.edited;
                be.dx = 0; be.dy = 0; be.w = 1; be.h = 1; // counts as an old board of its own with this content
                be.sync();
                break;
            }
        }
        level.getServer().execute(() -> { // after the block is really gone
            for (BlockPos n : around) if (board(level, n, facing) != null) regroup(level, n, facing);
        });
    }

    public static String clean(String s) {
        StringBuilder b = new StringBuilder();
        int lines = 1;
        for (int i = 0; i < s.length() && b.length() < NoticeBoardBlockEntity.MAX_LENGTH; i++) {
            char c = s.charAt(i);
            if (c == '\n') {
                if (++lines > NoticeBoardBlockEntity.MAX_LINES) break;
                b.append(c);
            } else if (c == '\t') b.append(' ');
            else if (c >= 32 && c != 127 && c != '§') b.append(c);
        }
        return b.toString();
    }

    private static NoticeBoardBlockEntity reachable(ServerPlayer p, BlockPos master) {
        if (!(p.level() instanceof ServerLevel level) || !level.isLoaded(master)) return null;
        if (!(level.getBlockEntity(master) instanceof NoticeBoardBlockEntity be) || !be.isMaster()) return null;
        // close to any part of the board
        double cx = master.getX() + 0.5, cy = master.getY() + 0.5, cz = master.getZ() + 0.5;
        double reach = 8 + Math.max(be.w, be.h);
        if (p.distanceToSqr(cx, cy, cz) > reach * reach) return null;
        return be;
    }

    public static boolean canEdit(ServerPlayer p, NoticeBoardBlockEntity be) {
        return !be.locked || p.getUUID().equals(be.owner) || CctvPerms.has(p, ADMIN);
    }

    public static void edit(ServerPlayer p, BlockPos master, String text, int color, boolean locked) {
        NoticeBoardBlockEntity be = reachable(p, master);
        if (be == null || !canEdit(p, be)) return;
        boolean mayLock = be.owner == null || p.getUUID().equals(be.owner) || CctvPerms.has(p, ADMIN);
        be.text = clean(text);
        be.color = Math.floorMod(color, NoticeBoardBlockEntity.COLORS);
        if (mayLock) be.locked = locked;
        if (be.owner == null) { be.owner = p.getUUID(); be.ownerName = p.getName().getString(); }
        be.editor = p.getName().getString();
        be.edited = System.currentTimeMillis();
        be.sync();
    }

    /** Ticks or unticks one checklist line (allowed for everyone who may edit). */
    public static void toggle(ServerPlayer p, BlockPos master, int line) {
        NoticeBoardBlockEntity be = reachable(p, master);
        if (be == null || !canEdit(p, be)) return;
        String[] lines = be.text.split("\n", -1);
        if (line < 0 || line >= lines.length) return;
        String l = lines[line], lead = l.substring(0, l.length() - l.stripLeading().length()), t = l.stripLeading();
        if (t.startsWith("[ ]")) t = "[x]" + t.substring(3);
        else if (t.startsWith("[]")) t = "[x]" + t.substring(2);
        else if (t.startsWith("[x]") || t.startsWith("[X]")) t = "[ ]" + t.substring(3);
        else return;
        lines[line] = lead + t;
        be.text = String.join("\n", lines);
        be.editor = p.getName().getString();
        be.edited = System.currentTimeMillis();
        be.sync();
    }
}
