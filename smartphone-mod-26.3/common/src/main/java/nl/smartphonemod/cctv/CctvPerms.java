package nl.smartphonemod.cctv;

import nl.smartphonemod.platform.Platform;
import net.minecraft.server.level.ServerPlayer;

/** CCTV permissions: {@code smartphone.cctv.view} and {@code smartphone.cctv.manage} (operators have both). */
public final class CctvPerms {
    private CctvPerms() {}

    public static final String VIEW = "smartphone.cctv.view";
    public static final String MANAGE = "smartphone.cctv.manage";
    /** Every permission of the mod. NeoForge wants to know them up front. */
    public static final java.util.List<String> ALL = java.util.List.of(VIEW, MANAGE, "smartphone.board.admin",
            "smartphone.jobs.admin", "smartphone.blockgram.admin", "smartphone.worldmap.admin");

    public static boolean has(ServerPlayer p, String node) {
        return Platform.get().hasPermission(p, node);
    }

    public static boolean canView(ServerPlayer p) {
        return has(p, VIEW) || canManage(p);
    }

    public static boolean canManage(ServerPlayer p) {
        return has(p, MANAGE);
    }
}
