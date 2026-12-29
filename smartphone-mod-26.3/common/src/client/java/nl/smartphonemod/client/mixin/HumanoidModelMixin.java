package nl.smartphonemod.client.mixin;

import nl.smartphonemod.client.PhoneWorld;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Arm pose while using a phone: one arm up looking at the screen, or both arms up holding it as a camera. */
@Mixin(HumanoidModel.class)
public class HumanoidModelMixin {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void smartphone$phonePose(HumanoidRenderState state, CallbackInfo ci) {
        PhoneWorld.Pose pose = state instanceof PhoneWorld.PoseHolder h ? h.smartphone$pose() : null;
        if (pose == null || state.isVisuallySwimming || state.isFallFlying) return;
        boolean right = pose.arm() == HumanoidArm.RIGHT;
        ModelPart holding = right ? rightArm : leftArm, other = right ? leftArm : rightArm;
        if (pose.use() == 2) {
            // Camera: both hands hold the phone up in front of the face.
            float x = head.xRot - 1.65f;
            rightArm.xRot = x;
            leftArm.xRot = x;
            rightArm.yRot = -0.42f + head.yRot;
            leftArm.yRot = 0.42f + head.yRot;
            rightArm.zRot = 0;
            leftArm.zRot = 0;
        } else {
            // Looking at the screen: forearm up, phone in front of the chest, head tilted down a bit.
            holding.xRot = -1.05f + head.xRot * 0.3f;
            holding.yRot = right ? -0.35f : 0.35f;
            holding.zRot = 0;
            other.xRot = other.xRot * 0.5f; // walk swing, damped
            head.xRot = Math.max(head.xRot, 0.35f);
        }
    }
}
