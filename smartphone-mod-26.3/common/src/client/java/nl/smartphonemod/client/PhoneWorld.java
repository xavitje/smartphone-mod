package nl.smartphonemod.client;

import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.registry.ModItems;
import nl.smartphonemod.registry.ModSounds;
import nl.smartphonemod.client.platform.ClientPlatform;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The phone as others see it: tells the server when you use your phone or camera (so your screen lights up and your
 * arm comes up for them), shows other players' poses, and the camera flash.
 */
public final class PhoneWorld {
    /** Pose for the player model: 0 none; 1 looking at the phone; 2 holding it up as a camera. Plus which arm. */
    public record Pose(int use, HumanoidArm arm) {}

    /** Added to the player render state by AvatarRenderStateMixin: carries the pose from the entity to the model. */
    public interface PoseHolder {
        Pose smartphone$pose();

        void smartphone$pose(Pose pose);
    }

    private static int sent = -1;
    private static long flashAt;
    private static float flashStrength;

    private PhoneWorld() {}

    /** What the local player is doing with the phone right now. */
    public static int localUse(Minecraft mc) {
        if (CameraMode.active()) return 2;
        if (mc.gui.screen() instanceof PhoneScreen || WalkMode.active()) return 1;
        return 0;
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null || !ClientPlatform.canSend(C2S.PhoneUse.ID)) {
            sent = -1;
            return;
        }
        int now = localUse(mc);
        if (now != sent) {
            sent = now;
            ClientPlatform.send(new C2S.PhoneUse(now));
        }
    }

    /** Pose for an entity being drawn, or null. */
    public static Pose poseFor(LivingEntity entity) {
        if (!(entity instanceof Player player)) return null;
        Minecraft mc = Minecraft.getInstance();
        int use = player == mc.player ? localUse(mc) : ClientPhoneState.phoneUse.getOrDefault(player.getId(), 0);
        if (use == 0) return null;
        HumanoidArm arm;
        if (player.getMainHandItem().is(ModItems.SMARTPHONE)) arm = player.getMainArm();
        else if (player.getOffhandItem().is(ModItems.SMARTPHONE)) arm = player.getMainArm().getOpposite();
        else return null; // the phone is in their pocket (opened with the hotkey): nothing to show
        return new Pose(use, arm);
    }

    /** A nearby player took a photo with the flash on. */
    public static void flash(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !(mc.level.getEntity(entityId) instanceof Player other)) return;
        Vec3 eye = other.getEyePosition();
        Vec3 at = eye.add(other.getLookAngle().scale(0.5)).add(0, -0.1, 0);
        mc.level.addParticle(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), at.x, at.y, at.z, 0, 0, 0);
        mc.level.playLocalSound(at.x, at.y, at.z, ModSounds.SHUTTER, SoundSource.PLAYERS, 0.7f, 1f, false);
        // Being photographed: a short white flash when you look toward the camera.
        Vec3 toThem = at.subtract(mc.player.getEyePosition());
        double dist = toThem.length();
        if (dist > 24 || dist < 0.01) return;
        double facing = mc.player.getLookAngle().dot(toThem.normalize());
        if (facing < 0.3) return;
        flashStrength = (float) ((1 - dist / 24) * Math.min(1, (facing - 0.3) / 0.5));
        flashAt = System.currentTimeMillis();
    }

    public static void render(GuiGraphicsExtractor g) {
        DeltaTracker delta = g.deltaTracker();
        long age = System.currentTimeMillis() - flashAt;
        if (age > 400 || flashStrength <= 0) return;
        int a = (int) (235 * flashStrength * (1 - age / 400f));
        if (a > 0) g.fill(0, 0, g.guiWidth(), g.guiHeight(), (a << 24) | 0xFFFFFF);
    }
}
