package nl.smartphonemod.block;

import nl.smartphonemod.server.BankService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * The deposit/withdraw machine that links physical items to the digital bank. Two blocks tall, like a door: the lower
 * half holds the block entity and drops the item, the upper half only gives it a body. ATMs placed before 2.8 were
 * one block; they get their upper half back the first time someone uses them.
 */
public class AtmBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    private static final Map<Direction, VoxelShape> LOWER = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 2, 16, 1, 16),        // plinth
            Block.box(1, 1, 4, 15, 16, 16),       // body
            Block.box(2, 13, 1, 14, 16, 4)));     // keypad desk
    private static final Map<Direction, VoxelShape> UPPER = Shapes.rotateHorizontal(Shapes.or(
            Block.box(1, 0, 4, 15, 13, 16),       // body around the screen
            Block.box(2, 2, 3.4, 14, 11, 4),      // screen
            Block.box(0.5, 13, 1.5, 15.5, 14, 16), // hood
            Block.box(1, 14, 3, 15, 16, 16)));    // light box

    public AtmBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER : UPPER).get(state.getValue(FACING));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxY() || !level.getBlockState(pos.above()).canBeReplaced(context)) return null;
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(HALF, DoubleBlockHalf.LOWER);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        // The upper half can't exist without its lower half. The lower half survives on its own (old one-block ATMs).
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER && dir == Direction.DOWN
                && !(neighbour.is(this) && neighbour.getValue(HALF) == DoubleBlockHalf.LOWER)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, level, ticks, pos, dir, neighbourPos, neighbour, random);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockPos below = pos.below();
            BlockState lower = level.getBlockState(below);
            if (lower.is(this) && lower.getValue(HALF) == DoubleBlockHalf.LOWER) {
                boolean drop = !player.preventsBlockDrops() && player.hasCorrectToolForDrops(lower);
                level.destroyBlock(below, drop, player); // the item drops from the lower half's loot table
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new AtmBlockEntity(pos, state) : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockState lower = level.getBlockState(pos.below());
            return lower.is(this) ? useWithoutItem(lower, level, pos.below(), player, hit) : InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            // An ATM from before 2.8 is one block: give it its upper half when there is room.
            BlockPos up = pos.above();
            BlockState above = level.getBlockState(up);
            if (!above.is(this) && above.canBeReplaced() && up.getY() < level.getMaxY()) {
                level.setBlock(up, state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
            }
            if (level.getBlockEntity(pos) instanceof AtmBlockEntity atm && player instanceof ServerPlayer serverPlayer) {
                nl.smartphonemod.platform.Net.send(serverPlayer, new nl.smartphonemod.network.S2C.AtmOpening(nl.smartphonemod.screen.CurrencyEntry.fromConfig()));
                serverPlayer.openMenu(atm);
                BankService.sendBankData(serverPlayer, "", "", true); // the screen shows the live balance
            }
        }
        return InteractionResult.SUCCESS;
    }
}
