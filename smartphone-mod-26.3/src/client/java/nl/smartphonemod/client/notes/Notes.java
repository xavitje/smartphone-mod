package nl.smartphonemod.client.notes;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import nl.smartphonemod.SmartphoneMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Notes from the Notes app. Kept only on this computer ({@code config/smartphone-notes.json}); the server never sees
 * them. A pinned note shows on your screen as a sticky note, at a place and size you choose.
 */
public final class Notes {
    public static final int MAX_LENGTH = 600, MAX_NOTES = 100;
    public static final int MIN_W = 60, MIN_H = 44, MAX_W = 260, MAX_H = 260;
    /** Sticky-note colours: yellow, pink, green, blue, purple. */
    public static final int[] COLORS = {0xFFFFE27A, 0xFFFFB3C7, 0xFFB8F0A6, 0xFFAEDCFF, 0xFFD7C2FF};

    public static final class Note {
        public long id;
        public String text = "";
        public int color;
        public boolean pinned;
        /** Top-left corner as a fraction of the screen (so it stays put when the window changes size). */
        public float x = 0.72f, y = 0.12f;
        /** Size in GUI pixels. */
        public int w = 100, h = 80;
        /** Only for previews (the Notes app grid): fixed text size instead of one that follows the width. */
        public transient float previewScale;
        /** A slight tilt, like a real sticky note (degrees). */
        public float tilt;
        public long updated;

        /** First line, for titles in lists. */
        public String title() {
            String t = text.strip();
            int nl = t.indexOf('\n');
            return nl < 0 ? t : t.substring(0, nl).strip();
        }

        /** The text after the first line. */
        public String rest() {
            String t = text.strip();
            int nl = t.indexOf('\n');
            return nl < 0 ? "" : t.substring(nl + 1).strip().replace('\n', ' ');
        }

        public int argb() {
            return COLORS[Math.floorMod(color, COLORS.length)];
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static List<Note> notes = new ArrayList<>();
    private static boolean loaded;

    private Notes() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("smartphone-notes.json");
    }

    /** All notes, newest edit first. */
    public static List<Note> all() {
        load();
        List<Note> out = new ArrayList<>(notes);
        out.sort((a, b) -> Long.compare(b.updated, a.updated));
        return out;
    }

    /** Pinned notes, in drawing order (the last one is on top). */
    public static List<Note> pinned() {
        load();
        List<Note> out = new ArrayList<>();
        for (Note n : notes) if (n.pinned) out.add(n);
        return out;
    }

    public static Note get(long id) {
        load();
        for (Note n : notes) if (n.id == id) return n;
        return null;
    }

    public static Note create() {
        load();
        Note n = new Note();
        n.id = System.currentTimeMillis();
        while (get(n.id) != null) n.id++;
        n.color = notes.size() % COLORS.length;
        n.tilt = (float) (Math.random() * 4 - 2);
        n.updated = System.currentTimeMillis();
        if (notes.size() >= MAX_NOTES) notes.remove(0);
        notes.add(n);
        return n;
    }

    public static void delete(Note n) {
        notes.remove(n);
        save();
    }

    /** Moves a note to the top of the pile (drawn last). */
    public static void bringToFront(Note n) {
        if (notes.remove(n)) notes.add(n);
    }

    /** Pins a note; a newly pinned note gets a free spot down the right side. */
    public static void pin(Note n, boolean pin) {
        if (pin && !n.pinned) {
            placeFree(n);
            bringToFront(n);
        }
        n.pinned = pin;
        save();
    }

    /** Finds a free spot for a newly pinned note: down the right edge, then a column further left. */
    private static void placeFree(Note n) {
        var win = net.minecraft.client.Minecraft.getInstance().getWindow();
        int sw = Math.max(200, win.getGuiScaledWidth()), sh = Math.max(150, win.getGuiScaledHeight());
        float s = StickyNote.screenScale();
        int nw = Math.round(n.w * s), nh = Math.round(StickyNote.height(n) * s);
        int gap = 8, x = sw - nw - gap;
        while (x > 0) {
            int y = gap;
            boolean moved = true;
            while (moved && y + nh <= sh - gap) {
                moved = false;
                for (Note o : pinned()) {
                    StickyNote.Rect p = StickyNote.place(o, sw, sh);
                    boolean overlap = x < p.x() + p.w() + gap && x + nw + gap > p.x() && y < p.y() + p.h() + gap && y + nh + gap > p.y();
                    if (overlap) {
                        y = p.y() + p.h() + gap;
                        moved = true;
                    }
                }
            }
            if (y + nh <= sh - gap) {
                n.x = x / (float) sw;
                n.y = y / (float) sh;
                return;
            }
            x -= nw + gap;
        }
        n.x = 0.5f;
        n.y = 0.1f;
    }

    public static void touch(Note n) {
        n.updated = System.currentTimeMillis();
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (Files.exists(file())) {
                try (Reader r = Files.newBufferedReader(file())) {
                    List<Note> list = GSON.fromJson(r, new TypeToken<List<Note>>() {}.getType());
                    if (list != null) {
                        list.removeIf(n -> n == null);
                        for (Note n : list) {
                            if (n.text == null) n.text = "";
                            if (n.text.length() > MAX_LENGTH) n.text = n.text.substring(0, MAX_LENGTH);
                            n.w = Math.max(MIN_W, Math.min(MAX_W, n.w));
                            n.h = Math.max(MIN_H, Math.min(MAX_H, n.h));
                        }
                        notes = new ArrayList<>(list);
                    }
                }
            }
        } catch (Exception e) {
            SmartphoneMod.LOGGER.warn("Could not read notes", e);
        }
    }

    public static void save() {
        try {
            Path f = file(), tmp = f.resolveSibling("smartphone-notes.json.tmp");
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(tmp)) {
                GSON.toJson(notes, w);
            }
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            SmartphoneMod.LOGGER.warn("Could not save notes", e);
        }
    }
}
