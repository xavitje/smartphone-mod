package nl.smartphonemod.board;

import nl.smartphonemod.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * One block of a notice board. The top-left block of a joined board (as seen from the front) is its "master": it holds
 * the text and draws the whole board. Every block knows where its master is ({@code dx} to the right, {@code dy} down).
 */
public class NoticeBoardBlockEntity extends BlockEntity {
    public static final int MAX_LENGTH = 2000, MAX_LINES = 60, COLORS = 5;

    /** This block's place in its board, and the board's size in blocks. */
    int dx, dy, w = 1, h = 1;
    String text = "";
    int color;
    boolean locked;
    @Nullable UUID owner;
    String ownerName = "", editor = "";
    long edited;

    public NoticeBoardBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.NOTICE_BOARD, pos, state);
    }

    public Direction facing() {
        BlockState s = getBlockState();
        return s.hasProperty(NoticeBoardBlock.FACING) ? s.getValue(NoticeBoardBlock.FACING) : Direction.NORTH;
    }

    /** "Right" as seen by someone standing in front of the board. */
    public static Direction right(Direction facing) {
        return facing.getCounterClockWise();
    }

    public boolean isMaster() {
        return dx == 0 && dy == 0;
    }

    public BlockPos masterPos() {
        return worldPosition.relative(right(facing()), -dx).below(-dy);
    }

    public int boardWidth() { return w; }
    public int boardHeight() { return h; }
    public String text() { return text; }
    public int color() { return color; }
    public boolean locked() { return locked; }
    public @Nullable UUID owner() { return owner; }
    public String ownerName() { return ownerName; }
    public String editor() { return editor; }
    public long edited() { return edited; }

    void setOwner(UUID id, String name) {
        owner = id;
        ownerName = name;
        sync();
    }

    void sync() {
        setChanged();
        if (level instanceof ServerLevel) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("Dx", dx);
        out.putInt("Dy", dy);
        out.putInt("W", w);
        out.putInt("H", h);
        out.putString("Text", text);
        out.putInt("Color", color);
        out.putBoolean("Locked", locked);
        if (owner != null) out.store("Owner", UUIDUtil.CODEC, owner);
        out.putString("OwnerName", ownerName);
        out.putString("Editor", editor);
        out.putLong("Edited", edited);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        dx = in.getIntOr("Dx", 0);
        dy = in.getIntOr("Dy", 0);
        w = Math.max(1, in.getIntOr("W", 1));
        h = Math.max(1, in.getIntOr("H", 1));
        text = in.getStringOr("Text", "");
        color = in.getIntOr("Color", 0);
        locked = in.getBooleanOr("Locked", false);
        owner = in.read("Owner", UUIDUtil.CODEC).orElse(null);
        ownerName = in.getStringOr("OwnerName", "");
        editor = in.getStringOr("Editor", "");
        edited = in.getLongOr("Edited", 0);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel sl) NoticeBoardService.removed(sl, this);
    }
}
