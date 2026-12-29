package nl.smartphonemod.client.item;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.client.ClientPhoneState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Item model layer for the phone's screen. It knows who holds the phone (unlike a plain special model), so the
 * screen can show your own lock screen in your hand, light up when another player is using their phone, and stay
 * dark otherwise. Used in {@code items/smartphone.json} as part of a composite model.
 */
public class PhoneScreenModel implements ItemModel {
    private static final Vector3fc[] EXTENTS = {
            new Vector3f(PhoneScreenRenderer.X0 / 16, PhoneScreenRenderer.Y0 / 16, PhoneScreenRenderer.Z / 16),
            new Vector3f(PhoneScreenRenderer.X1 / 16, PhoneScreenRenderer.Y1 / 16, PhoneScreenRenderer.Z / 16)};

    private final ModelRenderProperties properties;
    private final Matrix4fc transformation;

    PhoneScreenModel(ModelRenderProperties properties, Matrix4fc transformation) {
        this.properties = properties;
        this.transformation = transformation;
    }

    public static void register() {
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.ITEM_MODEL_TYPE, SmartphoneMod.id("phone_screen"), Unbaked.MAP_CODEC);
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack item, ItemModelResolver resolver, ItemDisplayContext context,
                       @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
        if (!context.firstPerson() && context != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && context != ItemDisplayContext.THIRD_PERSON_LEFT_HAND) return;
        if (!nl.smartphonemod.client.ClientConfig.get().screenInHand) return; // the plain (dark) phone
        LivingEntity holder = owner == null ? null : owner.asLivingEntity();
        if (holder == null) return;
        PhoneScreenRenderer.Screen screen;
        Minecraft mc = Minecraft.getInstance();
        if (holder == mc.player) {
            screen = PhoneScreenRenderer.Screen.lock(mc);
        } else {
            int use = ClientPhoneState.phoneUse.getOrDefault(holder.getId(), 0);
            if (use == 0) return; // dark screen (the base model)
            screen = PhoneScreenRenderer.Screen.glow(use);
        }
        output.appendModelIdentityElement(this);
        output.appendModelIdentityElement(screen);
        output.setAnimated();
        ItemStackRenderState.LayerRenderState layer = output.newLayer();
        layer.setExtents(() -> EXTENTS);
        layer.setLocalTransform(transformation);
        layer.setupSpecialModel(PhoneScreenRenderer.INSTANCE, screen);
        properties.applyToLayer(layer, context);
    }

    public record Unbaked(Identifier base) implements ItemModel.Unbaked {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("base").forGetter(Unbaked::base)).apply(i, Unbaked::new));

        @Override
        public void resolveDependencies(ResolvableModel.Resolver resolver) {
            resolver.markDependency(base);
        }

        @Override
        public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
            var baker = context.blockModelBaker();
            var model = baker.getModel(base);
            return new PhoneScreenModel(ModelRenderProperties.fromResolvedModel(baker, model, model.getTopTextureSlots()), transformation);
        }

        @Override
        public MapCodec<Unbaked> type() {
            return MAP_CODEC;
        }
    }
}
