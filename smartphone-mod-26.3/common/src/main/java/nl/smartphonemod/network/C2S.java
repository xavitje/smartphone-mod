package nl.smartphonemod.network;

import nl.smartphonemod.SmartphoneMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;
import java.util.UUID;

/**
 * Client-to-server packets. Every one of these is treated as an untrusted request:
 * the server re-checks that the phone is in hand and validates every field.
 */
public final class C2S {
    private C2S() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) {
        return new CustomPacketPayload.Type<>(SmartphoneMod.id(name));
    }

    // ------------------------------------------------------------------ bank

    public record BankRequest() implements CustomPacketPayload {
        public static final BankRequest INSTANCE = new BankRequest();
        public static final Type<BankRequest> ID = typeOf("bank_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, BankRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record BankTransfer(String target, long amount, String memo) implements CustomPacketPayload {
        public static final Type<BankTransfer> ID = typeOf("bank_transfer");
        public static final StreamCodec<RegistryFriendlyByteBuf, BankTransfer> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), BankTransfer::target,
                ByteBufCodecs.VAR_LONG, BankTransfer::amount,
                ByteBufCodecs.stringUtf8(64), BankTransfer::memo,
                BankTransfer::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** "Tikkie": ask {@code target} to pay you. */
    public record PayRequestCreate(String target, long amount, String memo) implements CustomPacketPayload {
        public static final Type<PayRequestCreate> ID = typeOf("pay_request_create");
        public static final StreamCodec<RegistryFriendlyByteBuf, PayRequestCreate> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), PayRequestCreate::target,
                ByteBufCodecs.VAR_LONG, PayRequestCreate::amount,
                ByteBufCodecs.stringUtf8(64), PayRequestCreate::memo,
                PayRequestCreate::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Pay or decline a request addressed to you; or cancel one you sent (accept=false on your own). */
    public record PayRequestRespond(long id, boolean accept) implements CustomPacketPayload {
        public static final Type<PayRequestRespond> ID = typeOf("pay_request_respond");
        public static final StreamCodec<RegistryFriendlyByteBuf, PayRequestRespond> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, PayRequestRespond::id,
                ByteBufCodecs.BOOL, PayRequestRespond::accept,
                PayRequestRespond::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record StandingOrderCreate(String target, long amount, int intervalDays, String memo) implements CustomPacketPayload {
        public static final Type<StandingOrderCreate> ID = typeOf("standing_order_create");
        public static final StreamCodec<RegistryFriendlyByteBuf, StandingOrderCreate> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), StandingOrderCreate::target,
                ByteBufCodecs.VAR_LONG, StandingOrderCreate::amount,
                ByteBufCodecs.VAR_INT, StandingOrderCreate::intervalDays,
                ByteBufCodecs.stringUtf8(64), StandingOrderCreate::memo,
                StandingOrderCreate::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record StandingOrderCancel(long id) implements CustomPacketPayload {
        public static final Type<StandingOrderCancel> ID = typeOf("standing_order_cancel");
        public static final StreamCodec<RegistryFriendlyByteBuf, StandingOrderCancel> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, StandingOrderCancel::id, StandingOrderCancel::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ messages

    public record ContactsRequest() implements CustomPacketPayload {
        public static final ContactsRequest INSTANCE = new ContactsRequest();
        public static final Type<ContactsRequest> ID = typeOf("contacts_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, ContactsRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record OpenThread(Conv conv) implements CustomPacketPayload {
        public static final Type<OpenThread> ID = typeOf("open_thread");
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenThread> CODEC = StreamCodec.composite(
                Conv.CODEC, OpenThread::conv, OpenThread::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** A message to a player or group; {@code photoId} > 0 attaches one of your photos. */
    public record SendMessage(Conv conv, String body, long photoId) implements CustomPacketPayload {
        public static final Type<SendMessage> ID = typeOf("send_message");
        public static final StreamCodec<RegistryFriendlyByteBuf, SendMessage> CODEC = StreamCodec.composite(
                Conv.CODEC, SendMessage::conv,
                ByteBufCodecs.stringUtf8(1024), SendMessage::body,
                ByteBufCodecs.VAR_LONG, SendMessage::photoId,
                SendMessage::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record GroupCreate(String name, List<UUID> members) implements CustomPacketPayload {
        public static final Type<GroupCreate> ID = typeOf("group_create");
        public static final StreamCodec<RegistryFriendlyByteBuf, GroupCreate> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(32), GroupCreate::name,
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(100)), GroupCreate::members,
                GroupCreate::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Add a member ({@code add=true}) or leave the group yourself ({@code add=false}, member ignored). */
    public record GroupMembership(long groupId, UUID member, boolean add) implements CustomPacketPayload {
        public static final Type<GroupMembership> ID = typeOf("group_membership");
        public static final StreamCodec<RegistryFriendlyByteBuf, GroupMembership> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GroupMembership::groupId,
                UUIDUtil.STREAM_CODEC, GroupMembership::member,
                ByteBufCodecs.BOOL, GroupMembership::add,
                GroupMembership::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ map & privacy

    /** Map app opened (true) or closed (false). Positions are only streamed while subscribed. */
    public record GpsSubscribe(boolean active) implements CustomPacketPayload {
        public static final Type<GpsSubscribe> ID = typeOf("gps_subscribe");
        public static final StreamCodec<RegistryFriendlyByteBuf, GpsSubscribe> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, GpsSubscribe::active, GpsSubscribe::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Who may see you on the map: 0 = nobody, 1 = friends, 2 = everyone. */
    public record GpsMode(int mode) implements CustomPacketPayload {
        public static final Type<GpsMode> ID = typeOf("gps_mode");
        public static final StreamCodec<RegistryFriendlyByteBuf, GpsMode> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, GpsMode::mode, GpsMode::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record FriendSet(UUID friend, boolean add) implements CustomPacketPayload {
        public static final Type<FriendSet> ID = typeOf("friend_set");
        public static final StreamCodec<RegistryFriendlyByteBuf, FriendSet> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, FriendSet::friend,
                ByteBufCodecs.BOOL, FriendSet::add,
                FriendSet::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Ask for waypoints, friends and privacy mode. */
    public record MapRequest() implements CustomPacketPayload {
        public static final MapRequest INSTANCE = new MapRequest();
        public static final Type<MapRequest> ID = typeOf("map_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, MapRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Save the player's current position as a waypoint. The server reads the position itself. */
    public record WaypointSave(String name) implements CustomPacketPayload {
        public static final Type<WaypointSave> ID = typeOf("waypoint_save");
        public static final StreamCodec<RegistryFriendlyByteBuf, WaypointSave> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(24), WaypointSave::name, WaypointSave::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record WaypointDelete(long id) implements CustomPacketPayload {
        public static final Type<WaypointDelete> ID = typeOf("waypoint_delete");
        public static final StreamCodec<RegistryFriendlyByteBuf, WaypointDelete> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, WaypointDelete::id, WaypointDelete::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ market

    public record MarketRequest(String query) implements CustomPacketPayload {
        public static final Type<MarketRequest> ID = typeOf("market_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(32), MarketRequest::query, MarketRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** List the whole stack in inventory slot {@code slot} for {@code price}. */
    public record MarketSell(int slot, long price) implements CustomPacketPayload {
        public static final Type<MarketSell> ID = typeOf("market_sell");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketSell> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MarketSell::slot,
                ByteBufCodecs.VAR_LONG, MarketSell::price,
                MarketSell::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Buy a listing ({@code buy=true}) or take back your own ({@code buy=false}). */
    public record MarketAction(long id, boolean buy) implements CustomPacketPayload {
        public static final Type<MarketAction> ID = typeOf("market_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketAction> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, MarketAction::id,
                ByteBufCodecs.BOOL, MarketAction::buy,
                MarketAction::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ camera

    public static final int MAX_PHOTO_BYTES = 60_000;

    /** A JPEG taken by the Camera app. Large payload: split by Fabric. */
    public record PhotoUpload(byte[] jpeg) implements CustomPacketPayload {
        public static final Type<PhotoUpload> ID = typeOf("photo_upload");
        public static final StreamCodec<RegistryFriendlyByteBuf, PhotoUpload> CODEC = StreamCodec.composite(
                ByteBufCodecs.byteArray(MAX_PHOTO_BYTES), PhotoUpload::jpeg, PhotoUpload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record PhotoRequest(long id) implements CustomPacketPayload {
        public static final Type<PhotoRequest> ID = typeOf("photo_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, PhotoRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, PhotoRequest::id, PhotoRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** List your photos ({@code deleteId} = 0), or delete one first. */
    public record Gallery(long deleteId) implements CustomPacketPayload {
        public static final Type<Gallery> ID = typeOf("gallery");
        public static final StreamCodec<RegistryFriendlyByteBuf, Gallery> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Gallery::deleteId, Gallery::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ 112

    public record Emergency() implements CustomPacketPayload {
        public static final Emergency INSTANCE = new Emergency();
        public static final Type<Emergency> ID = typeOf("emergency");
        public static final StreamCodec<RegistryFriendlyByteBuf, Emergency> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ hotkey

    /** The phone hotkey: the server opens the phone if one is in the inventory. */
    public record OpenRequest() implements CustomPacketPayload {
        public static final OpenRequest INSTANCE = new OpenRequest();
        public static final Type<OpenRequest> ID = typeOf("open_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ storage network

    /** Take items of one type out of the network (the storage screen with this container id must be open). */
    public record StorageExtract(int containerId, ItemStack proto, int amount, boolean toInventory) implements CustomPacketPayload {
        public static final Type<StorageExtract> ID = typeOf("storage_extract");
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageExtract> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, StorageExtract::containerId,
                ItemStack.OPTIONAL_STREAM_CODEC, StorageExtract::proto,
                ByteBufCodecs.VAR_INT, StorageExtract::amount,
                ByteBufCodecs.BOOL, StorageExtract::toInventory,
                StorageExtract::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Store the item on the cursor (all of it, or one). */
    public record StorageInsert(int containerId, boolean single) implements CustomPacketPayload {
        public static final Type<StorageInsert> ID = typeOf("storage_insert");
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageInsert> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, StorageInsert::containerId,
                ByteBufCodecs.BOOL, StorageInsert::single,
                StorageInsert::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record StorageHubsRequest() implements CustomPacketPayload {
        public static final StorageHubsRequest INSTANCE = new StorageHubsRequest();
        public static final Type<StorageHubsRequest> ID = typeOf("storage_hubs_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageHubsRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Phone: open a hub from anywhere. */
    public record StorageOpenRemote(String dimension, BlockPos pos) implements CustomPacketPayload {
        public static final Type<StorageOpenRemote> ID = typeOf("storage_open_remote");
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageOpenRemote> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), StorageOpenRemote::dimension,
                BlockPos.STREAM_CODEC, StorageOpenRemote::pos,
                StorageOpenRemote::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ parkour

    public record ParkourRequest() implements CustomPacketPayload {
        public static final ParkourRequest INSTANCE = new ParkourRequest();
        public static final Type<ParkourRequest> ID = typeOf("parkour_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, ParkourRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record ParkourBoardRequest(String course) implements CustomPacketPayload {
        public static final Type<ParkourBoardRequest> ID = typeOf("parkour_board_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, ParkourBoardRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(32), ParkourBoardRequest::course, ParkourBoardRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record ParkourChallenge(String course, String target) implements CustomPacketPayload {
        public static final Type<ParkourChallenge> ID = typeOf("parkour_challenge");
        public static final StreamCodec<RegistryFriendlyByteBuf, ParkourChallenge> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(32), ParkourChallenge::course,
                ByteBufCodecs.stringUtf8(16), ParkourChallenge::target,
                ParkourChallenge::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record ParkourRespond(boolean accept) implements CustomPacketPayload {
        public static final Type<ParkourRespond> ID = typeOf("parkour_respond");
        public static final StreamCodec<RegistryFriendlyByteBuf, ParkourRespond> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, ParkourRespond::accept, ParkourRespond::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ cctv

    public record CctvList() implements CustomPacketPayload {
        public static final CctvList INSTANCE = new CctvList();
        public static final Type<CctvList> ID = typeOf("cctv_list");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvList> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CctvView(String dimension, BlockPos pos) implements CustomPacketPayload {
        public static final Type<CctvView> ID = typeOf("cctv_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvView> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), CctvView::dimension, BlockPos.STREAM_CODEC, CctvView::pos, CctvView::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CctvStop() implements CustomPacketPayload {
        public static final CctvStop INSTANCE = new CctvStop();
        public static final Type<CctvStop> ID = typeOf("cctv_stop");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvStop> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CctvRotate(float yaw, float pitch) implements CustomPacketPayload {
        public static final Type<CctvRotate> ID = typeOf("cctv_rotate");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvRotate> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, CctvRotate::yaw, ByteBufCodecs.FLOAT, CctvRotate::pitch, CctvRotate::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CctvRename(String dimension, BlockPos pos, String name) implements CustomPacketPayload {
        public static final Type<CctvRename> ID = typeOf("cctv_rename");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvRename> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), CctvRename::dimension, BlockPos.STREAM_CODEC, CctvRename::pos,
                ByteBufCodecs.stringUtf8(24), CctvRename::name, CctvRename::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CctvMode(String dimension, BlockPos pos, boolean always) implements CustomPacketPayload {
        public static final Type<CctvMode> ID = typeOf("cctv_mode");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvMode> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), CctvMode::dimension, BlockPos.STREAM_CODEC, CctvMode::pos,
                ByteBufCodecs.BOOL, CctvMode::always, CctvMode::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** "I'm standing at this ATM": the server answers with the balance for its screen. */
    public record Typing(Conv conv) implements CustomPacketPayload {
        public static final Type<Typing> ID = typeOf("typing_ask");
        public static final StreamCodec<RegistryFriendlyByteBuf, Typing> CODEC = StreamCodec.composite(Conv.CODEC, Typing::conv, Typing::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** What you are doing with your phone, for other players to see: 0 = nothing, 1 = using it, 2 = camera. */
    public record PhoneUse(int state) implements CustomPacketPayload {
        public static final Type<PhoneUse> ID = typeOf("phone_use");
        public static final StreamCodec<RegistryFriendlyByteBuf, PhoneUse> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, PhoneUse::state, PhoneUse::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Biggest accepted video. Format: "SPV1", width, height, fps, frame count (ints), then per frame its length + a JPEG. */
    public static final int MAX_VIDEO_BYTES = 1_500_000;

    public record VideoUpload(byte[] data) implements CustomPacketPayload {
        public static final Type<VideoUpload> ID = typeOf("video_upload");
        public static final StreamCodec<RegistryFriendlyByteBuf, VideoUpload> CODEC = StreamCodec.composite(
                ByteBufCodecs.byteArray(MAX_VIDEO_BYTES), VideoUpload::data, VideoUpload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record VideoRequest(long id, boolean thumb) implements CustomPacketPayload {
        public static final Type<VideoRequest> ID = typeOf("video_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, VideoRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, VideoRequest::id, ByteBufCodecs.BOOL, VideoRequest::thumb, VideoRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record VideoDelete(long id) implements CustomPacketPayload {
        public static final Type<VideoDelete> ID = typeOf("video_delete");
        public static final StreamCodec<RegistryFriendlyByteBuf, VideoDelete> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, VideoDelete::id, VideoDelete::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Share one of your videos in a conversation. */
    public record ShareVideo(Conv conv, long id) implements CustomPacketPayload {
        public static final Type<ShareVideo> ID = typeOf("share_video");
        public static final StreamCodec<RegistryFriendlyByteBuf, ShareVideo> CODEC = StreamCodec.composite(
                Conv.CODEC, ShareVideo::conv, ByteBufCodecs.VAR_LONG, ShareVideo::id, ShareVideo::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Opening the World tab of the Map app (the server answers with S2C.WorldMapInfo). */
    public record WorldMapOpen() implements CustomPacketPayload {
        public static final WorldMapOpen INSTANCE = new WorldMapOpen();
        public static final Type<WorldMapOpen> ID = typeOf("worldmap_open");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapOpen> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Map tiles wanted (tile x in the high 32 bits, z in the low), nearest first; an empty list cancels. */
    public record WorldMapTiles(String dimension, int zoom, java.util.List<Long> tiles) implements CustomPacketPayload {
        public static final Type<WorldMapTiles> ID = typeOf("worldmap_tiles");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapTiles> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), WorldMapTiles::dimension, ByteBufCodecs.VAR_INT, WorldMapTiles::zoom,
                ByteBufCodecs.LONG.apply(ByteBufCodecs.list(32)), WorldMapTiles::tiles, WorldMapTiles::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Structures wanted in a block box (what is on screen). */
    public record WorldMapStructures(String dimension, int x0, int z0, int x1, int z1) implements CustomPacketPayload {
        public static final Type<WorldMapStructures> ID = typeOf("worldmap_structures_req");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapStructures> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), WorldMapStructures::dimension, ByteBufCodecs.VAR_INT, WorldMapStructures::x0,
                ByteBufCodecs.VAR_INT, WorldMapStructures::z0, ByteBufCodecs.VAR_INT, WorldMapStructures::x1, ByteBufCodecs.VAR_INT, WorldMapStructures::z1,
                WorldMapStructures::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Admin: whether players see a structure family on the world map. */
    public record WorldMapTypeToggle(String family, boolean visible) implements CustomPacketPayload {
        public static final Type<WorldMapTypeToggle> ID = typeOf("worldmap_type_toggle");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapTypeToggle> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), WorldMapTypeToggle::family, ByteBufCodecs.BOOL, WorldMapTypeToggle::visible, WorldMapTypeToggle::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Save a waypoint at a spot on the world map (only where you may see the map). */
    public record WorldMapWaypoint(String name, String dimension, int x, int z) implements CustomPacketPayload {
        public static final Type<WorldMapWaypoint> ID = typeOf("worldmap_waypoint");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapWaypoint> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), WorldMapWaypoint::name, ByteBufCodecs.stringUtf8(128), WorldMapWaypoint::dimension,
                ByteBufCodecs.VAR_INT, WorldMapWaypoint::x, ByteBufCodecs.VAR_INT, WorldMapWaypoint::z,
                WorldMapWaypoint::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Delete a chat message for yourself, or (your own message) for everyone. */
    public record MessageDelete(long id, boolean everyone) implements CustomPacketPayload {
        public static final Type<MessageDelete> ID = typeOf("message_delete");
        public static final StreamCodec<RegistryFriendlyByteBuf, MessageDelete> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, MessageDelete::id, ByteBufCodecs.BOOL, MessageDelete::everyone, MessageDelete::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** Notice board: new text, paper colour and lock (lock only counts for the owner and admins). */
    public record BoardEdit(net.minecraft.core.BlockPos pos, String text, int color, boolean locked) implements CustomPacketPayload {
        public static final Type<BoardEdit> ID = typeOf("board_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf, BoardEdit> CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, BoardEdit::pos, ByteBufCodecs.stringUtf8(4000), BoardEdit::text,
                ByteBufCodecs.VAR_INT, BoardEdit::color, ByteBufCodecs.BOOL, BoardEdit::locked, BoardEdit::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** Notice board: tick or untick a checklist line. */
    public record BoardToggle(net.minecraft.core.BlockPos pos, int line) implements CustomPacketPayload {
        public static final Type<BoardToggle> ID = typeOf("board_toggle");
        public static final StreamCodec<RegistryFriendlyByteBuf, BoardToggle> CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, BoardToggle::pos, ByteBufCodecs.VAR_INT, BoardToggle::line, BoardToggle::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** Admin: teleport to a spot on the world map (shift-click). */
    public record WorldMapTeleport(String dimension, int x, int z) implements CustomPacketPayload {
        public static final Type<WorldMapTeleport> ID = typeOf("worldmap_teleport");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapTeleport> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), WorldMapTeleport::dimension, ByteBufCodecs.VAR_INT, WorldMapTeleport::x, ByteBufCodecs.VAR_INT, WorldMapTeleport::z,
                WorldMapTeleport::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** Admin: generate a structure spot's chunk far enough to know whether the structure is really there. */
    public record WorldMapCheck(String dimension, int x, int z) implements CustomPacketPayload {
        public static final Type<WorldMapCheck> ID = typeOf("worldmap_check");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapCheck> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), WorldMapCheck::dimension, ByteBufCodecs.VAR_INT, WorldMapCheck::x, ByteBufCodecs.VAR_INT, WorldMapCheck::z,
                WorldMapCheck::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** A photo was taken with the flash on. */
    public record Flash() implements CustomPacketPayload {
        public static final Flash INSTANCE = new Flash();
        public static final Type<Flash> ID = typeOf("flash");
        public static final StreamCodec<RegistryFriendlyByteBuf, Flash> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Share where you are standing in a conversation (the server reads your position). */
    public record ShareLocation(Conv conv) implements CustomPacketPayload {
        public static final Type<ShareLocation> ID = typeOf("share_location");
        public static final StreamCodec<RegistryFriendlyByteBuf, ShareLocation> CODEC = StreamCodec.composite(Conv.CODEC, ShareLocation::conv, ShareLocation::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record AtmPeek(BlockPos pos) implements CustomPacketPayload {
        public static final Type<AtmPeek> ID = typeOf("atm_peek");
        public static final StreamCodec<RegistryFriendlyByteBuf, AtmPeek> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, AtmPeek::pos, AtmPeek::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CctvReplayRequest() implements CustomPacketPayload {
        public static final CctvReplayRequest INSTANCE = new CctvReplayRequest();
        public static final Type<CctvReplayRequest> ID = typeOf("cctv_replay_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvReplayRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ calls

    /** Biggest accepted call frame (a small JPEG). */
    public static final int MAX_CALL_FRAME = 40_000;

    /** {@code video}: a video call (cameras on) or a normal call (only sound and your face). */
    public record CallStart(UUID target, boolean video) implements CustomPacketPayload {
        public static final Type<CallStart> ID = typeOf("call_start");
        public static final StreamCodec<RegistryFriendlyByteBuf, CallStart> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, CallStart::target, ByteBufCodecs.BOOL, CallStart::video, CallStart::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CallAnswer(long id, boolean accept) implements CustomPacketPayload {
        public static final Type<CallAnswer> ID = typeOf("call_answer");
        public static final StreamCodec<RegistryFriendlyByteBuf, CallAnswer> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, CallAnswer::id, ByteBufCodecs.BOOL, CallAnswer::accept, CallAnswer::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CallEnd(long id) implements CustomPacketPayload {
        public static final Type<CallEnd> ID = typeOf("call_end");
        public static final StreamCodec<RegistryFriendlyByteBuf, CallEnd> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, CallEnd::id, CallEnd::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /**
     * One frame of your side of a call: a small JPEG (empty when your camera is off) and how you hold your head.
     * {@code flags}: see {@link CallFlags}.
     */
    public record CallFrame(long id, byte[] jpeg, float yaw, float pitch, int flags) implements CustomPacketPayload {
        public static final Type<CallFrame> ID = typeOf("call_frame");
        public static final StreamCodec<RegistryFriendlyByteBuf, CallFrame> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, CallFrame::id,
                ByteBufCodecs.byteArray(MAX_CALL_FRAME), CallFrame::jpeg,
                ByteBufCodecs.FLOAT, CallFrame::yaw,
                ByteBufCodecs.FLOAT, CallFrame::pitch,
                ByteBufCodecs.VAR_INT, CallFrame::flags,
                CallFrame::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CallLogRequest() implements CustomPacketPayload {
        public static final CallLogRequest INSTANCE = new CallLogRequest();
        public static final Type<CallLogRequest> ID = typeOf("call_log_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, CallLogRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Bits of {@link CallFrame#flags()}. */
    public static final class CallFlags {
        public static final int CAMERA = 1, SELFIE = 2, SNEAKING = 4, MOVING = 8, SWINGING = 16;
        private CallFlags() {}
    }

    // ------------------------------------------------------------------ smart home + flashlight

    public record SmartList() implements CustomPacketPayload {
        public static final SmartList INSTANCE = new SmartList();
        public static final Type<SmartList> ID = typeOf("smart_list");
        public static final StreamCodec<RegistryFriendlyByteBuf, SmartList> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record SmartSet(String dimension, BlockPos pos, boolean on) implements CustomPacketPayload {
        public static final Type<SmartSet> ID = typeOf("smart_set");
        public static final StreamCodec<RegistryFriendlyByteBuf, SmartSet> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), SmartSet::dimension, BlockPos.STREAM_CODEC, SmartSet::pos,
                ByteBufCodecs.BOOL, SmartSet::on, SmartSet::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** All of your own switches in a room on or off ({@code room} "" = the ones without a room). */
    public record SmartRoom(String room, boolean on) implements CustomPacketPayload {
        public static final Type<SmartRoom> ID = typeOf("smart_room");
        public static final StreamCodec<RegistryFriendlyByteBuf, SmartRoom> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), SmartRoom::room, ByteBufCodecs.BOOL, SmartRoom::on, SmartRoom::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record SmartEdit(String dimension, BlockPos pos, String name, String room, boolean shared) implements CustomPacketPayload {
        public static final Type<SmartEdit> ID = typeOf("smart_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf, SmartEdit> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), SmartEdit::dimension, BlockPos.STREAM_CODEC, SmartEdit::pos,
                ByteBufCodecs.stringUtf8(64), SmartEdit::name, ByteBufCodecs.stringUtf8(64), SmartEdit::room,
                ByteBufCodecs.BOOL, SmartEdit::shared, SmartEdit::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Flashlight(boolean on) implements CustomPacketPayload {
        public static final Type<Flashlight> ID = typeOf("flashlight");
        public static final StreamCodec<RegistryFriendlyByteBuf, Flashlight> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Flashlight::on, Flashlight::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ---------------------------------------------------------------- Blockgram

    /**
     * A page of posts: mode 0 = home (everyone, newest first), 1 = people you follow, 2 = one player's profile
     * ({@code profile} = name), 3 = search ({@code profile} = words; empty = explore).
     */
    public record GramFeed(int mode, String profile, long before) implements CustomPacketPayload {
        public static final Type<GramFeed> ID = typeOf("gram_feed_ask");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramFeed> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, GramFeed::mode, ByteBufCodecs.stringUtf8(64), GramFeed::profile,
                ByteBufCodecs.VAR_LONG, GramFeed::before, GramFeed::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record GramPost(long photo, String caption) implements CustomPacketPayload {
        public static final Type<GramPost> ID = typeOf("gram_post");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramPost> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GramPost::photo, ByteBufCodecs.stringUtf8(400), GramPost::caption, GramPost::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record GramLike(long post, boolean like) implements CustomPacketPayload {
        public static final Type<GramLike> ID = typeOf("gram_like");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramLike> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GramLike::post, ByteBufCodecs.BOOL, GramLike::like, GramLike::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** The comments of a post; with {@code text} non-empty, adds a comment first. */
    public record GramComment(long post, String text) implements CustomPacketPayload {
        public static final Type<GramComment> ID = typeOf("gram_comment");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramComment> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GramComment::post, ByteBufCodecs.stringUtf8(300), GramComment::text, GramComment::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Deletes a post ({@code comment} = 0) or one comment of it. */
    public record GramDelete(long post, long comment) implements CustomPacketPayload {
        public static final Type<GramDelete> ID = typeOf("gram_delete");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramDelete> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GramDelete::post, ByteBufCodecs.VAR_LONG, GramDelete::comment, GramDelete::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record GramFollow(String name, boolean follow) implements CustomPacketPayload {
        public static final Type<GramFollow> ID = typeOf("gram_follow");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramFollow> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), GramFollow::name, ByteBufCodecs.BOOL, GramFollow::follow, GramFollow::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Players whose name contains {@code query}; empty = suggestions (people you don't follow yet). */
    public record GramSearch(String query) implements CustomPacketPayload {
        public static final Type<GramSearch> ID = typeOf("gram_search");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramSearch> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), GramSearch::query, GramSearch::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Your profile text. */
    public record GramBio(String bio) implements CustomPacketPayload {
        public static final Type<GramBio> ID = typeOf("gram_bio");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramBio> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(400), GramBio::bio, GramBio::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Your Blockgram activity (also marks it as seen). */
    public record GramActivity() implements CustomPacketPayload {
        public static final GramActivity INSTANCE = new GramActivity();
        public static final Type<GramActivity> ID = typeOf("gram_activity_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramActivity> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ jobs

    public record JobList() implements CustomPacketPayload {
        public static final JobList INSTANCE = new JobList();
        public static final Type<JobList> ID = typeOf("job_list");
        public static final StreamCodec<RegistryFriendlyByteBuf, JobList> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** {@code here}: add the place where you stand, so the other player can navigate to it. */
    public record JobCreate(String title, String body, long reward, boolean here) implements CustomPacketPayload {
        public static final Type<JobCreate> ID = typeOf("job_create");
        public static final StreamCodec<RegistryFriendlyByteBuf, JobCreate> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(40), JobCreate::title, ByteBufCodecs.stringUtf8(200), JobCreate::body,
                ByteBufCodecs.VAR_LONG, JobCreate::reward, ByteBufCodecs.BOOL, JobCreate::here, JobCreate::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** {@code action}: see JobService. */
    public record JobAction(long id, int action) implements CustomPacketPayload {
        public static final Type<JobAction> ID = typeOf("job_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, JobAction> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, JobAction::id, ByteBufCodecs.VAR_INT, JobAction::action, JobAction::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
