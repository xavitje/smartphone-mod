package nl.smartphonemod.client.call;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import nl.smartphonemod.network.C2S;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Draws a player's head and shoulders facing you, like the front camera of a phone: their own skin, their head
 * following where they look. Uses their real entity when it is near you, otherwise a stand-in with their skin.
 */
public final class CallAvatar {
    private CallAvatar() {}

    private static RemotePlayer standIn;
    private static UUID standInFor;

    /** Smoothed look of the other side and of yourself (degrees), so turning shows as a head turn that settles. */
    private static final float[] REMOTE = new float[3], SELF = new float[3];

    private static AbstractClientPlayer entity(UUID uuid, String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || uuid == null) return null;
        if (uuid.equals(mc.player.getUUID())) return mc.player;
        Player near = mc.level.getPlayerByUUID(uuid);
        if (near instanceof AbstractClientPlayer p) return p;
        if (standIn == null || !uuid.equals(standInFor) || standIn.level() != mc.level) {
            PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(uuid);
            GameProfile profile = info != null ? info.getProfile() : new GameProfile(uuid, name == null || name.isEmpty() ? "?" : name);
            standIn = new RemotePlayer(mc.level, profile);
            standInFor = uuid;
        }
        return standIn;
    }

    /** The other side of the call. */
    public static void remote(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float zoom) {
        float[] look = look(REMOTE, CallClient.remoteYaw, CallClient.remotePitch);
        bust(g, entity(CallClient.peer, CallClient.peerName), x0, y0, x1, y1, look[0], look[1], CallClient.remoteFlags, zoom);
    }

    /** Yourself (the small preview). */
    public static void self(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float[] look = look(SELF, mc.player.getYHeadRot(), mc.player.getXRot());
        int flags = mc.player.isShiftKeyDown() ? C2S.CallFlags.SNEAKING : 0;
        if (mc.player.getDeltaMovement().horizontalDistanceSqr() > 0.002) flags |= C2S.CallFlags.MOVING;
        bust(g, mc.player, x0, y0, x1, y1, look[0], look[1], flags, 1f);
    }

    /** Head yaw relative to the "camera" (which turns with you, a bit late) and pitch, both eased. */
    private static float[] look(float[] s, float yaw, float pitch) {
        // s[0] = where the camera points (follows the yaw slowly), s[1] = shown head yaw, s[2] = shown pitch
        float diff = Mth.wrapDegrees(yaw - s[0]);
        if (Math.abs(diff) > 120) s[0] = yaw; // first frame or a big jump
        s[0] += Mth.wrapDegrees(yaw - s[0]) * 0.06f;
        float headYaw = Math.clamp(Mth.wrapDegrees(yaw - s[0]) * 0.8f, -40, 40);
        s[1] += (headYaw - s[1]) * 0.25f;
        s[2] += (Math.clamp(pitch * 0.6f, -35, 35) - s[2]) * 0.25f;
        return new float[]{s[1], s[2]};
    }

    @SuppressWarnings("unchecked")
    private static void bust(GuiGraphicsExtractor g, AbstractClientPlayer e, int x0, int y0, int x1, int y1,
                             float headYaw, float headPitch, int flags, float zoom) {
        if (e == null || x1 <= x0 || y1 <= y0) return;
        Minecraft mc = Minecraft.getInstance();
        EntityRenderer<? super LivingEntity, ?> renderer = mc.getEntityRenderDispatcher().getRenderer(e);
        EntityRenderState state = renderer.createRenderState(e, 1f);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.nameTag = null;
        state.scoreText = null;
        float time = (System.currentTimeMillis() % 3_600_000L) / 50f;
        state.ageInTicks = time;
        if (state instanceof LivingEntityRenderState l) {
            l.bodyRot = 180;
            l.yRot = -headYaw;
            l.xRot = headPitch;
            l.boundingBoxWidth /= l.scale;
            l.boundingBoxHeight /= l.scale;
            l.scale = 1;
            l.deathTime = 0;
            l.hasRedOverlay = false;
            boolean moving = (flags & C2S.CallFlags.MOVING) != 0;
            l.walkAnimationSpeed = moving ? 0.5f : 0;
            l.walkAnimationPos = moving ? time * 0.6f : 0;
        }
        if (state instanceof HumanoidRenderState h) {
            h.isCrouching = (flags & C2S.CallFlags.SNEAKING) != 0;
            h.isFallFlying = false;
            h.isVisuallySwimming = false;
            h.swimAmount = 0;
        }
        if (state instanceof AvatarRenderState a && e == standIn) { // a stand-in doesn't know which skin layers are on
            a.showHat = a.showJacket = a.showLeftSleeve = a.showRightSleeve = true;
        }
        int w = x1 - x0, h = y1 - y0;
        float size = Math.min(w * 0.74f, h * 0.52f) * zoom;
        // The point at the middle of the box: the face ends up a little above the middle, shoulders below.
        float centre = 1.72f - 0.10f * h / size;
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
        g.entity(state, size, new Vector3f(0, centre, 0), rotation, null, x0, y0, x1, y1);
    }
}
