package nl.smartphonemod.platform;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** What happens on the server. Fired by SmartphoneFabric and SmartphoneNeoForge. */
public final class Events {
    public static final Event<Consumer<MinecraftServer>> SERVER_STARTING = new Event<>();
    public static final Event<Consumer<MinecraftServer>> SERVER_STARTED = new Event<>();
    public static final Event<Consumer<MinecraftServer>> SERVER_STOPPING = new Event<>();
    public static final Event<Consumer<MinecraftServer>> SERVER_STOPPED = new Event<>();
    public static final Event<Consumer<MinecraftServer>> TICK_START = new Event<>();
    public static final Event<Consumer<MinecraftServer>> TICK_END = new Event<>();
    public static final Event<BiConsumer<ServerPlayer, MinecraftServer>> JOIN = new Event<>();
    public static final Event<BiConsumer<ServerPlayer, MinecraftServer>> LEAVE = new Event<>();
    public static final Event<Consumer<CommandDispatcher<CommandSourceStack>>> COMMANDS = new Event<>();
    public static final Event<BiConsumer<ServerLevel, LevelChunk>> CHUNK_LOAD = new Event<>();
    /** (entity that comes into view, the player who now sees it) */
    public static final Event<BiConsumer<Entity, ServerPlayer>> START_TRACKING = new Event<>();
    /** False stops the damage. */
    public static final Event<AllowDamage> ALLOW_DAMAGE = new Event<>();
    public static final Event<BiConsumer<LivingEntity, DamageSource>> DEATH = new Event<>();
    /** False keeps the block. */
    public static final Event<BreakBlock> BREAK_BLOCK = new Event<>();
    /** Anything but PASS replaces the normal action. On both sides. */
    public static final Event<UseBlock> USE_BLOCK = new Event<>();
    public static final Event<UseItem> USE_ITEM = new Event<>();

    private Events() {}

    @FunctionalInterface
    public interface AllowDamage {
        boolean allow(LivingEntity entity, DamageSource source, float amount);
    }

    @FunctionalInterface
    public interface BreakBlock {
        boolean allow(Level level, Player player, BlockPos pos);
    }

    @FunctionalInterface
    public interface UseBlock {
        InteractionResult use(Player player, Level level, InteractionHand hand, BlockHitResult hit);
    }

    @FunctionalInterface
    public interface UseItem {
        InteractionResult use(Player player, Level level, InteractionHand hand);
    }

    public static InteractionResult useBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        for (UseBlock l : USE_BLOCK.listeners()) {
            InteractionResult r = l.use(player, level, hand, hit);
            if (r != InteractionResult.PASS) return r;
        }
        return InteractionResult.PASS;
    }

    public static InteractionResult useItem(Player player, Level level, InteractionHand hand) {
        for (UseItem l : USE_ITEM.listeners()) {
            InteractionResult r = l.use(player, level, hand);
            if (r != InteractionResult.PASS) return r;
        }
        return InteractionResult.PASS;
    }
}
