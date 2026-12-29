package nl.smartphonemod.storage;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import nl.smartphonemod.registry.ModBlockEntities;
import net.minecraft.world.MenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.UUID;
import java.util.stream.LongStream;

/**
 * The storage hub: remembers which containers are linked to it (as packed block positions in its own
 * dimension), who placed it and its name. The items themselves always stay in the linked containers.
 */
public class StorageHubBlockEntity extends BlockEntity implements MenuProvider {
    private final LongLinkedOpenHashSet links = new LongLinkedOpenHashSet();
    private UUID owner;
    private String ownerName = "";
    private String name = "";

    /** Set just before openMenu() for a remote (phone) session. */
    private transient boolean openingRemote;

    // ------------------------------------------------------------------ live display (synced to clients)

    /** One tile on the hub's display: an item type and how many of it the network holds. */
    public record DisplayEntry(net.minecraft.world.item.ItemStack item, long count) {
        public static final Codec<DisplayEntry> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                net.minecraft.world.item.ItemStack.CODEC.fieldOf("item").forGetter(DisplayEntry::item),
                Codec.LONG.fieldOf("count").forGetter(DisplayEntry::count)).apply(i, DisplayEntry::new));
    }

    private java.util.List<DisplayEntry> display = java.util.List.of();
    private int displayChests, displayFill;
    /** Goes up each time the hub is opened through a phone; clients flash the light on top when it changes. */
    private int remoteOpens;
    private transient long nextRefresh;

    public java.util.List<DisplayEntry> display() {
        return display;
    }

    public int displayChests() {
        return displayChests;
    }

    /** How full the network's slots are, 0-100. */
    public int displayFill() {
        return displayFill;
    }

    public int remoteOpens() {
        return remoteOpens;
    }

    /** Server tick: refreshes the display every 5 seconds while a player is close enough to read it. */
    public static void serverTick(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, StorageHubBlockEntity hub) {
        if (!(level instanceof ServerLevel serverLevel) || (level.getGameTime() + pos.hashCode()) % 20 != 0) return;
        long now = System.currentTimeMillis();
        if (now < hub.nextRefresh) return;
        boolean near = false;
        for (ServerPlayer p : serverLevel.players()) {
            if (p.blockPosition().distSqr(pos) <= 24 * 24) {
                near = true;
                break;
            }
        }
        if (!near) return;
        hub.nextRefresh = now + 5000;
        hub.refreshDisplay(serverLevel);
    }

    /** Recounts the linked (loaded) containers and sends the result to clients if it changed. */
    public void refreshDisplay(ServerLevel level) {
        StorageNetwork.Resolved r = StorageNetwork.resolve(level, this, false);
        StorageNetwork.Snapshot snap = StorageNetwork.scan(r.containers());
        java.util.List<DisplayEntry> top = new java.util.ArrayList<>();
        snap.totals().object2LongEntrySet().stream()
                .sorted((a, b) -> Long.compare(b.getLongValue(), a.getLongValue()))
                .limit(9)
                .forEach(e -> top.add(new DisplayEntry(e.getKey().copyWithCount(1), e.getLongValue())));
        int fill = snap.totalSlots() == 0 ? 0 : (int) Math.round(snap.usedSlots() * 100.0 / snap.totalSlots());
        if (fill == displayFill && r.linked() == displayChests && sameDisplay(top)) return;
        display = java.util.List.copyOf(top);
        displayChests = r.linked();
        displayFill = fill;
        sync();
    }

    private boolean sameDisplay(java.util.List<DisplayEntry> other) {
        if (other.size() != display.size()) return false;
        for (int i = 0; i < other.size(); i++) {
            DisplayEntry a = other.get(i), b = display.get(i);
            if (a.count() != b.count() || !net.minecraft.world.item.ItemStack.isSameItemSameComponents(a.item(), b.item())) return false;
        }
        return true;
    }

    /** Ask for a quick refresh (after items went in or out). */
    public void displayDirty() {
        nextRefresh = Math.min(nextRefresh, System.currentTimeMillis() + 500);
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    private void writeDisplay(ValueOutput output) {
        output.store("Display", DisplayEntry.CODEC.listOf(), display);
        output.putInt("DisplayChests", displayChests);
        output.putInt("DisplayFill", displayFill);
        output.putInt("RemoteOpens", remoteOpens);
    }

    private void readDisplay(ValueInput input) {
        display = input.read("Display", DisplayEntry.CODEC.listOf()).orElse(java.util.List.of());
        displayChests = input.getIntOr("DisplayChests", 0);
        displayFill = input.getIntOr("DisplayFill", 0);
        remoteOpens = input.getIntOr("RemoteOpens", 0);
    }

    /** Clients only get the display, not the (possibly thousands of) linked positions. */
    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) {
        try (var reporter = new net.minecraft.util.ProblemReporter.ScopedCollector(problemPath(), org.slf4j.LoggerFactory.getLogger("smartphone"))) {
            var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(reporter, registries);
            writeDisplay(out);
            return out.buildResult();
        }
    }

    public StorageHubBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STORAGE_HUB, pos, state);
    }

    // ------------------------------------------------------------------ links

    public LongLinkedOpenHashSet links() {
        return links;
    }

    public boolean isLinked(BlockPos pos) {
        return links.contains(pos.asLong());
    }

    public boolean link(BlockPos pos) {
        boolean added = links.add(pos.asLong());
        if (added) setChanged();
        return added;
    }

    public boolean unlink(BlockPos pos) {
        boolean removed = links.remove(pos.asLong());
        if (removed) setChanged();
        return removed;
    }

    public void unlinkAll(java.util.Collection<Long> positions) {
        boolean changed = false;
        for (long p : positions) changed |= links.remove(p);
        if (changed) setChanged();
    }

    // ------------------------------------------------------------------ owner & name

    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public void setOwner(UUID owner, String ownerName) {
        this.owner = owner;
        this.ownerName = ownerName == null ? "" : ownerName;
        setChanged();
    }

    /** The name shown in the screen and the phone; falls back to the default. */
    public String displayName() {
        return name.isBlank() ? Component.translatable("block.smartphone.storage_hub").getString() : name;
    }

    public String rawName() {
        return name;
    }

    public void setName(String name) {
        this.name = name == null ? "" : name.strip();
        if (this.name.length() > 32) this.name = this.name.substring(0, 32);
        setChanged();
    }

    // ------------------------------------------------------------------ menu

    /** Opens the storage screen for a player who is not standing at the hub (phone). */
    public void openRemote(ServerPlayer player) {
        remoteOpens++;
        sync();
        openingRemote = true;
        try {
            open(player);
        } finally {
            openingRemote = false;
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.literal(displayName());
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        if (!(level instanceof ServerLevel serverLevel)) return null;
        return new StorageMenu(containerId, inventory, openingData(), serverLevel);
    }

    /** Opens the screen: first what the client needs to know, then the menu itself. */
    public void open(ServerPlayer player) {
        nl.smartphonemod.platform.Net.send(player, new nl.smartphonemod.network.S2C.StorageOpening(openingData()));
        player.openMenu(this);
    }

    public StorageMenu.OpenData openingData() {
        return new StorageMenu.OpenData(worldPosition, openingRemote, displayName());
    }

    // ------------------------------------------------------------------ save / load

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("Links", Codec.LONG_STREAM, LongStream.of(links.toLongArray()));
        if (owner != null) output.store("Owner", UUIDUtil.CODEC, owner);
        output.putString("OwnerName", ownerName);
        output.putString("HubName", name);
        writeDisplay(output);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        links.clear();
        input.read("Links", Codec.LONG_STREAM).ifPresent(s -> s.forEach(links::add));
        owner = input.read("Owner", UUIDUtil.CODEC).orElse(null);
        ownerName = input.getStringOr("OwnerName", "");
        name = input.getStringOr("HubName", "");
        readDisplay(input);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel serverLevel) StorageService.hubRemoved(serverLevel, pos);
    }
}
