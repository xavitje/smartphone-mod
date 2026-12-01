package nl.smartphonemod.client.worldmap;

import nl.smartphonemod.client.ClientConfig;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import nl.smartphonemod.worldmap.StructureTypes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Structures the server told us about (per dimension), and asking for the ones on screen. */
public final class WorldStructures {
    private static String dim;
    private static final List<S2C.StructureEntry> LIST = new ArrayList<>();
    private static int[] box; // the area the list covers
    private static long askedAt, changedAt;
    private static int[] wanted;
    private static double askedFromX, askedFromZ;

    private WorldStructures() {}

    public static List<S2C.StructureEntry> all(String d) {
        return d != null && d.equals(dim) ? LIST : List.of();
    }

    /** Asks for the structures in the view box (debounced; again after you moved a bit). */
    public static void want(String d, int x0, int z0, int x1, int z1, double px, double pz) {
        long now = System.currentTimeMillis();
        boolean covered = d.equals(dim) && box != null && x0 >= box[0] && z0 >= box[1] && x1 <= box[2] && z1 <= box[3];
        boolean moved = Math.hypot(px - askedFromX, pz - askedFromZ) > 96;
        if (covered && !moved) return;
        int[] w = {x0, z0, x1, z1};
        if (wanted == null || !java.util.Arrays.equals(w, wanted)) {
            wanted = w;
            changedAt = now;
            return;
        }
        if (now - changedAt < 350 || now - askedAt < 1000) return; // wait until the view stops moving
        // ask for a bit more than the screen, so small pans don't need a new request
        int mx = (x1 - x0) / 4, mz = (z1 - z0) / 4;
        ask(d, x0 - mx, z0 - mz, x1 + mx, z1 + mz, px, pz);
    }

    public static void ask(String d, int x0, int z0, int x1, int z1, double px, double pz) {
        if (!ClientPlayNetworking.canSend(C2S.WorldMapStructures.ID)) return;
        askedAt = System.currentTimeMillis();
        askedFromX = px;
        askedFromZ = pz;
        ClientPlayNetworking.send(new C2S.WorldMapStructures(d, x0, z0, x1, z1));
    }

    public static void receive(S2C.WorldMapStructures p) {
        if (!p.dimension().equals(dim)) {
            dim = p.dimension();
            LIST.clear();
        }
        LIST.removeIf(e -> e.x() >= p.x0() && e.x() <= p.x1() && e.z() >= p.z0() && e.z() <= p.z1());
        LIST.addAll(p.structures());
        if (LIST.size() > 20000) LIST.subList(0, LIST.size() - 20000).clear();
        box = new int[]{p.x0(), p.z0(), p.x1(), p.z1()};
    }

    public static boolean hidden(String family) {
        return ClientConfig.get().hiddenStructures.contains(family);
    }

    public static void setHidden(String family, boolean hide) {
        var list = ClientConfig.get().hiddenStructures;
        list.remove(family);
        if (hide) list.add(family);
        ClientConfig.save();
    }

    public static String name(String familyOrId) {
        String fam = StructureTypes.family(familyOrId);
        String p = fam.substring(fam.indexOf(':') + 1);
        return Component.translatableWithFallback("smartphone.structure." + p, p.replace('_', ' ')).getString();
    }

    /** Name of the exact variant ("Village (desert)"). */
    public static String variantName(String id) {
        String fam = StructureTypes.family(id), base = name(fam);
        String p = id.substring(id.indexOf(':') + 1);
        if (p.equals(fam) || !p.startsWith(fam)) return base;
        String v = p.substring(fam.length()).replace('_', ' ').strip();
        return v.isEmpty() ? base : base + " (" + Component.translatableWithFallback("smartphone.structure.variant." + v.replace(' ', '_'), v).getString() + ")";
    }

    public static void clear() {
        LIST.clear();
        dim = null;
        box = null;
        wanted = null;
    }
}
