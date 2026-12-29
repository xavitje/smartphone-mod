package nl.smartphonemod.smarthome;

import nl.smartphonemod.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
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

import java.util.UUID;

/** A smart switch's name (shown on its screen), room, owner and whether the owner's friends may switch it. */
public class SmartSwitchBlockEntity extends BlockEntity {
    public static final int MAX_NAME = 20;
    private String name = "", room = "";
    private UUID owner;
    private String ownerName = "";
    private boolean shared = true;

    public SmartSwitchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SMART_SWITCH, pos, state);
    }

    public String name() {
        return name;
    }

    public String displayName() {
        return name.isBlank() ? "Schakelaar" : name;
    }

    public String room() {
        return room;
    }

    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public boolean shared() {
        return shared;
    }

    public void setOwner(UUID owner, String name) {
        this.owner = owner;
        this.ownerName = name == null ? "" : name;
        sync();
    }

    public void setName(String n) {
        name = clean(n, MAX_NAME);
        sync();
    }

    public void setRoom(String r) {
        room = clean(r, MAX_NAME);
        sync();
    }

    public void setShared(boolean s) {
        shared = s;
        sync();
    }

    static String clean(String s, int max) {
        s = s == null ? "" : s.replaceAll("[\\p{Cntrl}§]", "").strip();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString("SwitchName", name);
        output.putString("Room", room);
        output.putString("OwnerName", ownerName);
        output.putBoolean("Shared", shared);
        if (owner != null) output.store("Owner", UUIDUtil.CODEC, owner);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        name = input.getStringOr("SwitchName", "");
        room = input.getStringOr("Room", "");
        ownerName = input.getStringOr("OwnerName", "");
        shared = input.getBooleanOr("Shared", true);
        owner = input.read("Owner", UUIDUtil.CODEC).orElse(null);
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
        if (level instanceof ServerLevel serverLevel) SmartHomeService.removed(serverLevel, pos);
    }
}
