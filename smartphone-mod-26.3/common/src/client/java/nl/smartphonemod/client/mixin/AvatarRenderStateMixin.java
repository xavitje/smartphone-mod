package nl.smartphonemod.client.mixin;

import nl.smartphonemod.client.PhoneWorld;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public class AvatarRenderStateMixin implements PhoneWorld.PoseHolder {
    @Unique private PhoneWorld.Pose smartphone$pose;

    @Override
    public PhoneWorld.Pose smartphone$pose() {
        return smartphone$pose;
    }

    @Override
    public void smartphone$pose(PhoneWorld.Pose pose) {
        smartphone$pose = pose;
    }
}
