package nl.smartphonemod.network;

import nl.smartphonemod.SmartphoneMod;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/** Server-to-client packets. The client only ever displays what these contain. */
public final class S2C {
    private S2C() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) {
        return new CustomPacketPayload.Type<>(SmartphoneMod.id(name));
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, String> STR = ByteBufCodecs.STRING_UTF8.cast();

    // ------------------------------------------------------------------ general

    /** Server rules the client needs to show (fees, limits). Sent on join. */
    public record ServerInfo(double transferFeePercent, long transferFeeMinimum, double marketFeePercent,
                             double dailyInterestPercent, boolean emergencyToAll, int maxMessageLength)
            implements CustomPacketPayload {
        public static final Type<ServerInfo> ID = typeOf("server_info");
        public static final StreamCodec<RegistryFriendlyByteBuf, ServerInfo> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, ServerInfo::transferFeePercent,
                ByteBufCodecs.VAR_LONG, ServerInfo::transferFeeMinimum,
                ByteBufCodecs.DOUBLE, ServerInfo::marketFeePercent,
                ByteBufCodecs.DOUBLE, ServerInfo::dailyInterestPercent,
                ByteBufCodecs.BOOL, ServerInfo::emergencyToAll,
                ByteBufCodecs.VAR_INT, ServerInfo::maxMessageLength,
                ServerInfo::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }

        public long feeFor(long amount) {
            if (transferFeePercent <= 0) return 0;
            return Math.max(transferFeeMinimum, (long) Math.floor(amount * transferFeePercent / 100.0));
        }
    }

    /** The server validated the right-click: open the phone with this initial state. */
    public record AtmBalance(long balance) implements CustomPacketPayload {
        public static final Type<AtmBalance> ID = typeOf("atm_balance");
        public static final StreamCodec<RegistryFriendlyByteBuf, AtmBalance> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, AtmBalance::balance, AtmBalance::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record OpenPhone(long balance, int unread, int gpsMode) implements CustomPacketPayload {
        public static final Type<OpenPhone> ID = typeOf("open_phone");
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPhone> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, OpenPhone::balance,
                ByteBufCodecs.VAR_INT, OpenPhone::unread,
                ByteBufCodecs.VAR_INT, OpenPhone::gpsMode,
                OpenPhone::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** A notification for the corner pop-up (and the phone's banner). {@code app} picks the icon. */
    public record Notify(String app, Component title, Component body, String link) implements CustomPacketPayload {
        public static final Type<Notify> ID = typeOf("notify");
        public static final StreamCodec<RegistryFriendlyByteBuf, Notify> CODEC = StreamCodec.composite(
                STR, Notify::app,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Notify::title,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Notify::body,
                STR, Notify::link,
                Notify::new);

        public Notify(String app, Component title, Component body) {
            this(app, title, body, "");
        }

        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ bank

    /** One line on the bank statement. {@code amount} is signed from the viewer's perspective. */
    public record TxEntry(String type, String counterparty, long amount, long fee, String memo, long timestamp) {
        public static final StreamCodec<RegistryFriendlyByteBuf, TxEntry> CODEC = StreamCodec.composite(
                STR, TxEntry::type,
                STR, TxEntry::counterparty,
                ByteBufCodecs.VAR_LONG, TxEntry::amount,
                ByteBufCodecs.VAR_LONG, TxEntry::fee,
                STR, TxEntry::memo,
                ByteBufCodecs.VAR_LONG, TxEntry::timestamp,
                TxEntry::new);
    }

    /** An open payment request. {@code incoming} means the viewer is asked to pay. */
    public record RequestEntry(long id, String otherName, long amount, String memo, boolean incoming, long timestamp) {
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, RequestEntry::id,
                STR, RequestEntry::otherName,
                ByteBufCodecs.VAR_LONG, RequestEntry::amount,
                STR, RequestEntry::memo,
                ByteBufCodecs.BOOL, RequestEntry::incoming,
                ByteBufCodecs.VAR_LONG, RequestEntry::timestamp,
                RequestEntry::new);
    }

    /** A standing order. {@code incoming} means the viewer receives the money. */
    public record OrderEntry(long id, String otherName, long amount, int intervalDays, long daysUntilNext,
                             String memo, boolean incoming) {
        public static final StreamCodec<RegistryFriendlyByteBuf, OrderEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, OrderEntry::id,
                STR, OrderEntry::otherName,
                ByteBufCodecs.VAR_LONG, OrderEntry::amount,
                ByteBufCodecs.VAR_INT, OrderEntry::intervalDays,
                ByteBufCodecs.VAR_LONG, OrderEntry::daysUntilNext,
                STR, OrderEntry::memo,
                ByteBufCodecs.BOOL, OrderEntry::incoming,
                OrderEntry::new);
    }

    /**
     * Balance, statement, requests and standing orders. {@code statusKey} is an optional translation key
     * describing the result of the last action (empty when there is none), with '|'-separated arguments.
     */
    public record BankData(long balance, List<TxEntry> history, List<RequestEntry> requests, List<OrderEntry> orders,
                           String statusKey, String statusArg, boolean ok) implements CustomPacketPayload {
        public static final Type<BankData> ID = typeOf("bank_data");
        public static final StreamCodec<RegistryFriendlyByteBuf, BankData> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, BankData::balance,
                TxEntry.CODEC.apply(ByteBufCodecs.list()), BankData::history,
                RequestEntry.CODEC.apply(ByteBufCodecs.list()), BankData::requests,
                OrderEntry.CODEC.apply(ByteBufCodecs.list()), BankData::orders,
                STR, BankData::statusKey,
                STR, BankData::statusArg,
                ByteBufCodecs.BOOL, BankData::ok,
                BankData::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ messages

    public record ContactEntry(UUID uuid, String name, boolean online, int unread, boolean friend) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ContactEntry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, ContactEntry::uuid,
                STR, ContactEntry::name,
                ByteBufCodecs.BOOL, ContactEntry::online,
                ByteBufCodecs.VAR_INT, ContactEntry::unread,
                ByteBufCodecs.BOOL, ContactEntry::friend,
                ContactEntry::new);
    }

    public record GroupEntry(long id, String name, int members, int unread) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GroupEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GroupEntry::id,
                STR, GroupEntry::name,
                ByteBufCodecs.VAR_INT, GroupEntry::members,
                ByteBufCodecs.VAR_INT, GroupEntry::unread,
                GroupEntry::new);
    }

    public record Contacts(List<ContactEntry> contacts, List<GroupEntry> groups) implements CustomPacketPayload {
        public static final Type<Contacts> ID = typeOf("contacts");
        public static final StreamCodec<RegistryFriendlyByteBuf, Contacts> CODEC = StreamCodec.composite(
                ContactEntry.CODEC.apply(ByteBufCodecs.list()), Contacts::contacts,
                GroupEntry.CODEC.apply(ByteBufCodecs.list()), Contacts::groups,
                Contacts::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /**
     * One chat message. {@code kind}: 0 text, 1 payment request card ({@code data} = "id|amount|memo"),
     * 2 shared location ("dimension|x|y|z"), 3 video, 4 deleted for everyone. {@code read}: the other person has read it
     * (own direct messages only). {@code id}: the message's number, for deleting it.
     */
    public record MessageEntry(long id, boolean mine, String sender, String body, long photoId, long timestamp, int kind, String data, boolean read) {
        public static final int TEXT = 0, PAY_REQUEST = 1, LOCATION = 2, VIDEO = 3, DELETED = 4;
        public static final StreamCodec<RegistryFriendlyByteBuf, MessageEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, MessageEntry::id,
                ByteBufCodecs.BOOL, MessageEntry::mine,
                STR, MessageEntry::sender,
                STR, MessageEntry::body,
                ByteBufCodecs.VAR_LONG, MessageEntry::photoId,
                ByteBufCodecs.VAR_LONG, MessageEntry::timestamp,
                ByteBufCodecs.VAR_INT, MessageEntry::kind,
                STR, MessageEntry::data,
                ByteBufCodecs.BOOL, MessageEntry::read,
                MessageEntry::new);
    }

    /** The other person opened (read) the direct conversation: refresh it if it's on screen. */
    public record ThreadRead(Conv conv) implements CustomPacketPayload {
        public static final Type<ThreadRead> ID = typeOf("thread_read");
        public static final StreamCodec<RegistryFriendlyByteBuf, ThreadRead> CODEC = StreamCodec.composite(Conv.CODEC, ThreadRead::conv, ThreadRead::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Someone is typing in a conversation (shown for a few seconds). */
    public record Typing(Conv conv, String name) implements CustomPacketPayload {
        public static final Type<Typing> ID = typeOf("typing");
        public static final StreamCodec<RegistryFriendlyByteBuf, Typing> CODEC = StreamCodec.composite(
                Conv.CODEC, Typing::conv, STR, Typing::name, Typing::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** History of one conversation (oldest first). For groups, {@code members} lists everyone. */
    public record ChatThread(Conv conv, String title, boolean online, List<String> members, List<MessageEntry> messages)
            implements CustomPacketPayload {
        public static final Type<ChatThread> ID = typeOf("thread");
        public static final StreamCodec<RegistryFriendlyByteBuf, ChatThread> CODEC = StreamCodec.composite(
                Conv.CODEC, ChatThread::conv,
                STR, ChatThread::title,
                ByteBufCodecs.BOOL, ChatThread::online,
                STR.apply(ByteBufCodecs.list()), ChatThread::members,
                MessageEntry.CODEC.apply(ByteBufCodecs.list()), ChatThread::messages,
                ChatThread::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Push: someone just sent you (or one of your groups) a message. */
    public record NewMessage(Conv conv, String fromName, String groupName, String body, boolean photo, long timestamp)
            implements CustomPacketPayload {
        public static final Type<NewMessage> ID = typeOf("new_message");
        public static final StreamCodec<RegistryFriendlyByteBuf, NewMessage> CODEC = StreamCodec.composite(
                Conv.CODEC, NewMessage::conv,
                STR, NewMessage::fromName,
                STR, NewMessage::groupName,
                STR, NewMessage::body,
                ByteBufCodecs.BOOL, NewMessage::photo,
                ByteBufCodecs.VAR_LONG, NewMessage::timestamp,
                NewMessage::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Total unread messages (drives the badge on the app icon and the HUD). */
    public record UnreadCount(int count, boolean onLogin) implements CustomPacketPayload {
        public static final Type<UnreadCount> ID = typeOf("unread_count");
        public static final StreamCodec<RegistryFriendlyByteBuf, UnreadCount> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UnreadCount::count,
                ByteBufCodecs.BOOL, UnreadCount::onLogin,
                UnreadCount::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ map

    /** Coordinates are sent as whole blocks: plenty for a map dot and smaller on the wire. */
    public record PlayerPos(UUID uuid, String name, int x, int z, float yaw, boolean friend) {
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayerPos> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PlayerPos::uuid,
                STR, PlayerPos::name,
                ByteBufCodecs.VAR_INT, PlayerPos::x,
                ByteBufCodecs.VAR_INT, PlayerPos::z,
                ByteBufCodecs.FLOAT, PlayerPos::yaw,
                ByteBufCodecs.BOOL, PlayerPos::friend,
                PlayerPos::new);
    }

    public record Positions(List<PlayerPos> players) implements CustomPacketPayload {
        public static final Type<Positions> ID = typeOf("positions");
        public static final StreamCodec<RegistryFriendlyByteBuf, Positions> CODEC = StreamCodec.composite(
                PlayerPos.CODEC.apply(ByteBufCodecs.list()), Positions::players, Positions::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record FriendEntry(UUID uuid, String name) {
        public static final StreamCodec<RegistryFriendlyByteBuf, FriendEntry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, FriendEntry::uuid,
                STR, FriendEntry::name,
                FriendEntry::new);
    }

    public record WaypointEntry(long id, String name, String dimension, int x, int y, int z) {
        public static final StreamCodec<RegistryFriendlyByteBuf, WaypointEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, WaypointEntry::id,
                STR, WaypointEntry::name,
                STR, WaypointEntry::dimension,
                ByteBufCodecs.VAR_INT, WaypointEntry::x,
                ByteBufCodecs.VAR_INT, WaypointEntry::y,
                ByteBufCodecs.VAR_INT, WaypointEntry::z,
                WaypointEntry::new);
    }

    /** Privacy mode, friends and waypoints. */
    public record MapData(int gpsMode, List<FriendEntry> friends, List<WaypointEntry> waypoints) implements CustomPacketPayload {
        public static final Type<MapData> ID = typeOf("map_data");
        public static final StreamCodec<RegistryFriendlyByteBuf, MapData> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MapData::gpsMode,
                FriendEntry.CODEC.apply(ByteBufCodecs.list()), MapData::friends,
                WaypointEntry.CODEC.apply(ByteBufCodecs.list()), MapData::waypoints,
                MapData::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ market

    public record ListingEntry(long id, String seller, ItemStack item, long price, boolean mine) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ListingEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, ListingEntry::id,
                STR, ListingEntry::seller,
                ItemStack.OPTIONAL_STREAM_CODEC, ListingEntry::item,
                ByteBufCodecs.VAR_LONG, ListingEntry::price,
                ByteBufCodecs.BOOL, ListingEntry::mine,
                ListingEntry::new);
    }

    public record MarketData(List<ListingEntry> listings, String statusKey, String statusArg, boolean ok)
            implements CustomPacketPayload {
        public static final Type<MarketData> ID = typeOf("market_data");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketData> CODEC = StreamCodec.composite(
                ListingEntry.CODEC.apply(ByteBufCodecs.list()), MarketData::listings,
                STR, MarketData::statusKey,
                STR, MarketData::statusArg,
                ByteBufCodecs.BOOL, MarketData::ok,
                MarketData::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ camera

    public record PhotoData(long id, byte[] jpeg) implements CustomPacketPayload {
        public static final Type<PhotoData> ID = typeOf("photo_data");
        public static final StreamCodec<RegistryFriendlyByteBuf, PhotoData> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, PhotoData::id,
                ByteBufCodecs.byteArray(C2S.MAX_PHOTO_BYTES), PhotoData::jpeg,
                PhotoData::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Your photos, newest first. {@code justTaken} is the id of a photo that was just saved (0 if none). */
    public record VideoEntry(long id, int frames, int fps) {
        public static final StreamCodec<RegistryFriendlyByteBuf, VideoEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, VideoEntry::id, ByteBufCodecs.VAR_INT, VideoEntry::frames, ByteBufCodecs.VAR_INT, VideoEntry::fps, VideoEntry::new);

        public float seconds() {
            return frames / (float) Math.max(1, fps);
        }
    }

    public record GalleryData(List<Long> photos, long justTaken, List<VideoEntry> videos, long justRecorded) implements CustomPacketPayload {
        public static final Type<GalleryData> ID = typeOf("gallery_data");
        public static final StreamCodec<RegistryFriendlyByteBuf, GalleryData> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()), GalleryData::photos,
                ByteBufCodecs.VAR_LONG, GalleryData::justTaken,
                VideoEntry.CODEC.apply(ByteBufCodecs.list()), GalleryData::videos,
                ByteBufCodecs.VAR_LONG, GalleryData::justRecorded,
                GalleryData::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ 112

    public record EmergencyAlert(UUID from, String name, int x, int y, int z, String dimension) implements CustomPacketPayload {
        public static final Type<EmergencyAlert> ID = typeOf("emergency_alert");
        public static final StreamCodec<RegistryFriendlyByteBuf, EmergencyAlert> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, EmergencyAlert::from,
                STR, EmergencyAlert::name,
                ByteBufCodecs.VAR_INT, EmergencyAlert::x,
                ByteBufCodecs.VAR_INT, EmergencyAlert::y,
                ByteBufCodecs.VAR_INT, EmergencyAlert::z,
                STR, EmergencyAlert::dimension,
                EmergencyAlert::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ storage network

    public record StorageEntry(ItemStack item, long count) {
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageEntry> CODEC = StreamCodec.composite(
                ItemStack.OPTIONAL_STREAM_CODEC, StorageEntry::item,
                ByteBufCodecs.VAR_LONG, StorageEntry::count,
                StorageEntry::new);
    }

    /** Everything in a hub's network, for the open storage screen with this container id. */
    public record StorageContents(int containerId, List<StorageEntry> entries, int linked, int unavailable,
                                  int usedSlots, int totalSlots) implements CustomPacketPayload {
        public static final Type<StorageContents> ID = typeOf("storage_contents");
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageContents> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, StorageContents::containerId,
                StorageEntry.CODEC.apply(ByteBufCodecs.list()), StorageContents::entries,
                ByteBufCodecs.VAR_INT, StorageContents::linked,
                ByteBufCodecs.VAR_INT, StorageContents::unavailable,
                ByteBufCodecs.VAR_INT, StorageContents::usedSlots,
                ByteBufCodecs.VAR_INT, StorageContents::totalSlots,
                StorageContents::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record HubEntry(String dimension, int x, int y, int z, String name, String owner, boolean mine) {
        public static final StreamCodec<RegistryFriendlyByteBuf, HubEntry> CODEC = StreamCodec.composite(
                STR, HubEntry::dimension,
                ByteBufCodecs.VAR_INT, HubEntry::x,
                ByteBufCodecs.VAR_INT, HubEntry::y,
                ByteBufCodecs.VAR_INT, HubEntry::z,
                STR, HubEntry::name,
                STR, HubEntry::owner,
                ByteBufCodecs.BOOL, HubEntry::mine,
                HubEntry::new);
    }

    public record StorageHubs(List<HubEntry> hubs, boolean remoteEnabled, long fee) implements CustomPacketPayload {
        public static final Type<StorageHubs> ID = typeOf("storage_hubs");
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageHubs> CODEC = StreamCodec.composite(
                HubEntry.CODEC.apply(ByteBufCodecs.list()), StorageHubs::hubs,
                ByteBufCodecs.BOOL, StorageHubs::remoteEnabled,
                ByteBufCodecs.VAR_LONG, StorageHubs::fee,
                StorageHubs::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ parkour

    public record ParkourCourse(String name, String display, int checkpoints, int x, int y, int z, String dimension,
                                long myBest, String recordName, long recordMs, int myRank, int players) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ParkourCourse> CODEC = StreamCodec.composite(
                STR, ParkourCourse::name,
                STR, ParkourCourse::display,
                ByteBufCodecs.VAR_INT, ParkourCourse::checkpoints,
                ByteBufCodecs.VAR_INT, ParkourCourse::x,
                ByteBufCodecs.VAR_INT, ParkourCourse::y,
                ByteBufCodecs.VAR_INT, ParkourCourse::z,
                STR, ParkourCourse::dimension,
                ByteBufCodecs.VAR_LONG, ParkourCourse::myBest,
                STR, ParkourCourse::recordName,
                ByteBufCodecs.VAR_LONG, ParkourCourse::recordMs,
                ByteBufCodecs.VAR_INT, ParkourCourse::myRank,
                ByteBufCodecs.VAR_INT, ParkourCourse::players,
                ParkourCourse::new);
    }

    /** All courses, plus a pending race invite (empty strings if none). */
    public record ParkourCourses(List<ParkourCourse> courses, String inviteFrom, String inviteCourse) implements CustomPacketPayload {
        public static final Type<ParkourCourses> ID = typeOf("parkour_courses");
        public static final StreamCodec<RegistryFriendlyByteBuf, ParkourCourses> CODEC = StreamCodec.composite(
                ParkourCourse.CODEC.apply(ByteBufCodecs.list()), ParkourCourses::courses,
                STR, ParkourCourses::inviteFrom,
                STR, ParkourCourses::inviteCourse,
                ParkourCourses::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record ParkourBoardEntry(int rank, String name, long ms, int wins, boolean me) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ParkourBoardEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ParkourBoardEntry::rank,
                STR, ParkourBoardEntry::name,
                ByteBufCodecs.VAR_LONG, ParkourBoardEntry::ms,
                ByteBufCodecs.VAR_INT, ParkourBoardEntry::wins,
                ByteBufCodecs.BOOL, ParkourBoardEntry::me,
                ParkourBoardEntry::new);
    }

    public record ParkourBoard(String course, String display, List<ParkourBoardEntry> entries, int myRank, long myBest,
                               int myRuns, int myWins) implements CustomPacketPayload {
        public static final Type<ParkourBoard> ID = typeOf("parkour_board");
        public static final StreamCodec<RegistryFriendlyByteBuf, ParkourBoard> CODEC = StreamCodec.composite(
                STR, ParkourBoard::course,
                STR, ParkourBoard::display,
                ParkourBoardEntry.CODEC.apply(ByteBufCodecs.list()), ParkourBoard::entries,
                ByteBufCodecs.VAR_INT, ParkourBoard::myRank,
                ByteBufCodecs.VAR_LONG, ParkourBoard::myBest,
                ByteBufCodecs.VAR_INT, ParkourBoard::myRuns,
                ByteBufCodecs.VAR_INT, ParkourBoard::myWins,
                ParkourBoard::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ cctv

    /** Whether this player may see the CCTV app / manage cameras. */
    public record CctvAccess(boolean view, boolean manage) implements CustomPacketPayload {
        public static final Type<CctvAccess> ID = typeOf("cctv_access");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvAccess> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, CctvAccess::view, ByteBufCodecs.BOOL, CctvAccess::manage, CctvAccess::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** {@code always}: always on (else motion detection); {@code active}: recording right now. */
    public record CctvCamera(String dimension, net.minecraft.core.BlockPos pos, String name, boolean online, int viewers, boolean sameDim,
                             boolean always, boolean active) {
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvCamera> CODEC = StreamCodec.composite(
                STR, CctvCamera::dimension,
                net.minecraft.core.BlockPos.STREAM_CODEC, CctvCamera::pos,
                STR, CctvCamera::name,
                ByteBufCodecs.BOOL, CctvCamera::online,
                ByteBufCodecs.VAR_INT, CctvCamera::viewers,
                ByteBufCodecs.BOOL, CctvCamera::sameDim,
                ByteBufCodecs.BOOL, CctvCamera::always,
                ByteBufCodecs.BOOL, CctvCamera::active,
                CctvCamera::new);
    }

    public record CctvCameras(List<CctvCamera> cameras) implements CustomPacketPayload {
        public static final Type<CctvCameras> ID = typeOf("cctv_cameras");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvCameras> CODEC = StreamCodec.composite(
                CctvCamera.CODEC.apply(ByteBufCodecs.list()), CctvCameras::cameras, CctvCameras::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** The server now tracks the world from this camera: switch the view. */
    public record CctvViewStart(net.minecraft.core.BlockPos pos, String name, boolean canControl) implements CustomPacketPayload {
        public static final Type<CctvViewStart> ID = typeOf("cctv_view_start");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvViewStart> CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, CctvViewStart::pos,
                STR, CctvViewStart::name,
                ByteBufCodecs.BOOL, CctvViewStart::canControl,
                CctvViewStart::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record CctvViewEnd(String reasonKey, String reasonFallback) implements CustomPacketPayload {
        public static final Type<CctvViewEnd> ID = typeOf("cctv_view_end");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvViewEnd> CODEC = StreamCodec.composite(
                STR, CctvViewEnd::reasonKey, STR, CctvViewEnd::reasonFallback, CctvViewEnd::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** The last 30 seconds around a camera (compressed, see CctvRecorder). */
    public record CctvRecording(net.minecraft.core.BlockPos pos, byte[] data) implements CustomPacketPayload {
        public static final Type<CctvRecording> ID = typeOf("cctv_recording");
        public static final StreamCodec<RegistryFriendlyByteBuf, CctvRecording> CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, CctvRecording::pos,
                ByteBufCodecs.byteArray(8 * 1024 * 1024), CctvRecording::data,
                CctvRecording::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Another player started or stopped using their phone (see C2S.PhoneUse). */
    public record PhoneUse(int entityId, int state) implements CustomPacketPayload {
        public static final Type<PhoneUse> ID = typeOf("phone_use_state");
        public static final StreamCodec<RegistryFriendlyByteBuf, PhoneUse> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, PhoneUse::entityId, ByteBufCodecs.VAR_INT, PhoneUse::state, PhoneUse::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** A nearby player took a photo with the flash on. */
    public record Flash(int entityId) implements CustomPacketPayload {
        public static final Type<Flash> ID = typeOf("flash_fx");
        public static final StreamCodec<RegistryFriendlyByteBuf, Flash> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Flash::entityId, Flash::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** A video (or only its first frame, as thumbnail). See C2S.VideoUpload for the format. */
    public record VideoData(long id, boolean thumb, byte[] data) implements CustomPacketPayload {
        public static final Type<VideoData> ID = typeOf("video_data");
        public static final StreamCodec<RegistryFriendlyByteBuf, VideoData> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, VideoData::id, ByteBufCodecs.BOOL, VideoData::thumb,
                ByteBufCodecs.byteArray(C2S.MAX_VIDEO_BYTES), VideoData::data, VideoData::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** What the player may see on the world map. */
    public record WorldMapInfo(boolean enabled, boolean admin, int radius, List<String> dimensions, int structureRadius,
                               List<String> playerStructures) implements CustomPacketPayload {
        public static final Type<WorldMapInfo> ID = typeOf("worldmap_info");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapInfo> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, WorldMapInfo::enabled, ByteBufCodecs.BOOL, WorldMapInfo::admin, ByteBufCodecs.VAR_INT, WorldMapInfo::radius,
                ByteBufCodecs.stringUtf8(128).apply(ByteBufCodecs.list(64)), WorldMapInfo::dimensions,
                ByteBufCodecs.VAR_INT, WorldMapInfo::structureRadius,
                ByteBufCodecs.stringUtf8(128).apply(ByteBufCodecs.list(256)), WorldMapInfo::playerStructures, WorldMapInfo::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** One 64×64 biome tile: palette of biome ids and compressed pixel indices (255 = not visible to you). */
    public record WorldMapTile(String dimension, int zoom, int x, int z, List<String> palette, byte[] pixels, boolean masked) implements CustomPacketPayload {
        public static final Type<WorldMapTile> ID = typeOf("worldmap_tile");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapTile> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), WorldMapTile::dimension, ByteBufCodecs.VAR_INT, WorldMapTile::zoom,
                ByteBufCodecs.VAR_INT, WorldMapTile::x, ByteBufCodecs.VAR_INT, WorldMapTile::z,
                ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(256)), WorldMapTile::palette,
                ByteBufCodecs.byteArray(8192), WorldMapTile::pixels, ByteBufCodecs.BOOL, WorldMapTile::masked, WorldMapTile::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** A structure on the world map: its id, block position and status (0 possible, 1 confirmed). */
    public record StructureEntry(String type, int x, int z, int status) {
        public static final StreamCodec<RegistryFriendlyByteBuf, StructureEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), StructureEntry::type, ByteBufCodecs.VAR_INT, StructureEntry::x,
                ByteBufCodecs.VAR_INT, StructureEntry::z, ByteBufCodecs.VAR_INT, StructureEntry::status, StructureEntry::new);
    }

    /** All structures you may see in a box (replaces what the client had there). */
    public record WorldMapStructures(String dimension, int x0, int z0, int x1, int z1, List<StructureEntry> structures) implements CustomPacketPayload {
        public static final Type<WorldMapStructures> ID = typeOf("worldmap_structures");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorldMapStructures> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), WorldMapStructures::dimension, ByteBufCodecs.VAR_INT, WorldMapStructures::x0,
                ByteBufCodecs.VAR_INT, WorldMapStructures::z0, ByteBufCodecs.VAR_INT, WorldMapStructures::x1, ByteBufCodecs.VAR_INT, WorldMapStructures::z1,
                StructureEntry.CODEC.apply(ByteBufCodecs.list(20000)), WorldMapStructures::structures, WorldMapStructures::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ calls

    /** Call states for {@link CallUpdate}. */
    public static final int CALL_ENDED = 0, CALL_OUTGOING = 1, CALL_INCOMING = 2, CALL_ACTIVE = 3;

    /**
     * The state of your call changed. {@code reason}: translation key shown when it ended ("" = nothing to say).
     * {@code video}: started as a video call. {@code voice}: you hear each other (Simple Voice Chat on both sides).
     */
    public record CallUpdate(long id, UUID peer, String peerName, int state, String reason, boolean video, boolean voice)
            implements CustomPacketPayload {
        public static final Type<CallUpdate> ID = typeOf("call_update");
        public static final StreamCodec<RegistryFriendlyByteBuf, CallUpdate> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, CallUpdate::id,
                UUIDUtil.STREAM_CODEC, CallUpdate::peer,
                STR, CallUpdate::peerName,
                ByteBufCodecs.VAR_INT, CallUpdate::state,
                STR, CallUpdate::reason,
                ByteBufCodecs.BOOL, CallUpdate::video,
                ByteBufCodecs.BOOL, CallUpdate::voice,
                CallUpdate::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** A frame from the other side of your call (see C2S.CallFrame). */
    public record CallFrame(long id, byte[] jpeg, float yaw, float pitch, int flags) implements CustomPacketPayload {
        public static final Type<CallFrame> ID = typeOf("call_frame_in");
        public static final StreamCodec<RegistryFriendlyByteBuf, CallFrame> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, CallFrame::id,
                ByteBufCodecs.byteArray(C2S.MAX_CALL_FRAME), CallFrame::jpeg,
                ByteBufCodecs.FLOAT, CallFrame::yaw,
                ByteBufCodecs.FLOAT, CallFrame::pitch,
                ByteBufCodecs.VAR_INT, CallFrame::flags,
                CallFrame::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** {@code status}: 0 answered, 1 missed, 2 declined, 3 no answer / busy. */
    public record CallEntry(UUID peer, String name, boolean outgoing, int status, long time, int seconds, boolean video) {
        public static final StreamCodec<RegistryFriendlyByteBuf, CallEntry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, CallEntry::peer,
                STR, CallEntry::name,
                ByteBufCodecs.BOOL, CallEntry::outgoing,
                ByteBufCodecs.VAR_INT, CallEntry::status,
                ByteBufCodecs.VAR_LONG, CallEntry::time,
                ByteBufCodecs.VAR_INT, CallEntry::seconds,
                ByteBufCodecs.BOOL, CallEntry::video,
                CallEntry::new);
    }

    public record CallLog(List<CallEntry> calls) implements CustomPacketPayload {
        public static final Type<CallLog> ID = typeOf("call_log");
        public static final StreamCodec<RegistryFriendlyByteBuf, CallLog> CODEC = StreamCodec.composite(
                CallEntry.CODEC.apply(ByteBufCodecs.list(100)), CallLog::calls, CallLog::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ smart home

    public record SmartEntry(String dimension, net.minecraft.core.BlockPos pos, String name, String room, boolean on,
                             String owner, boolean mine, boolean shared) {
        public static final StreamCodec<RegistryFriendlyByteBuf, SmartEntry> CODEC = StreamCodec.composite(
                STR, SmartEntry::dimension,
                net.minecraft.core.BlockPos.STREAM_CODEC, SmartEntry::pos,
                STR, SmartEntry::name,
                STR, SmartEntry::room,
                ByteBufCodecs.BOOL, SmartEntry::on,
                STR, SmartEntry::owner,
                ByteBufCodecs.BOOL, SmartEntry::mine,
                ByteBufCodecs.BOOL, SmartEntry::shared,
                SmartEntry::new);
    }

    public record SmartSwitches(List<SmartEntry> switches) implements CustomPacketPayload {
        public static final Type<SmartSwitches> ID = typeOf("smart_switches");
        public static final StreamCodec<RegistryFriendlyByteBuf, SmartSwitches> CODEC = StreamCodec.composite(
                SmartEntry.CODEC.apply(ByteBufCodecs.list(512)), SmartSwitches::switches, SmartSwitches::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ---------------------------------------------------------------- Blockgram

    /** {@code followed}: you follow the owner, or it is your own post. */
    public record GramEntry(long id, String owner, long photo, String caption, long time, int likes, boolean liked,
                            int comments, boolean canDelete, boolean followed) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GramEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GramEntry::id, STR, GramEntry::owner, ByteBufCodecs.VAR_LONG, GramEntry::photo,
                STR, GramEntry::caption, ByteBufCodecs.VAR_LONG, GramEntry::time, ByteBufCodecs.VAR_INT, GramEntry::likes,
                ByteBufCodecs.BOOL, GramEntry::liked, ByteBufCodecs.VAR_INT, GramEntry::comments,
                ByteBufCodecs.BOOL, GramEntry::canDelete, ByteBufCodecs.BOOL, GramEntry::followed, GramEntry::new);

        public GramEntry withLike(boolean like) {
            return new GramEntry(id, owner, photo, caption, time, Math.max(0, likes + (like == liked ? 0 : like ? 1 : -1)), like, comments, canDelete, followed);
        }

        public GramEntry withFollowed(boolean f) {
            return new GramEntry(id, owner, photo, caption, time, likes, liked, comments, canDelete, f);
        }
    }

    /** Who a profile belongs to: counts, and whether you follow them. */
    public record GramProfile(String name, String bio, int posts, int followers, int following, boolean followed, boolean me) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GramProfile> CODEC = StreamCodec.composite(
                STR, GramProfile::name, STR, GramProfile::bio, ByteBufCodecs.VAR_INT, GramProfile::posts,
                ByteBufCodecs.VAR_INT, GramProfile::followers, ByteBufCodecs.VAR_INT, GramProfile::following,
                ByteBufCodecs.BOOL, GramProfile::followed, ByteBufCodecs.BOOL, GramProfile::me, GramProfile::new);

        public GramProfile withFollowed(boolean f) {
            return new GramProfile(name, bio, posts, Math.max(0, followers + (f == followed ? 0 : f ? 1 : -1)), following, f, me);
        }
    }

    public record GramUser(String name, int followers, int posts, boolean followed) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GramUser> CODEC = StreamCodec.composite(
                STR, GramUser::name, ByteBufCodecs.VAR_INT, GramUser::followers, ByteBufCodecs.VAR_INT, GramUser::posts,
                ByteBufCodecs.BOOL, GramUser::followed, GramUser::new);
    }

    /** Players found for {@code query} (empty = suggestions). */
    public record GramUsers(String query, List<GramUser> users) implements CustomPacketPayload {
        public static final Type<GramUsers> ID = typeOf("gram_users");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramUsers> CODEC = StreamCodec.composite(
                STR, GramUsers::query, GramUser.CODEC.apply(ByteBufCodecs.list(50)), GramUsers::users, GramUsers::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** A page of posts for {@code (mode, profile)}; {@code append} = more of the same list, {@code more} = another page exists. */
    public record GramFeed(int mode, String profile, boolean append, boolean more, List<GramEntry> posts,
                           java.util.Optional<GramProfile> info) implements CustomPacketPayload {
        public static final Type<GramFeed> ID = typeOf("gram_feed");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramFeed> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, GramFeed::mode, STR, GramFeed::profile, ByteBufCodecs.BOOL, GramFeed::append,
                ByteBufCodecs.BOOL, GramFeed::more, GramEntry.CODEC.apply(ByteBufCodecs.list(64)), GramFeed::posts,
                ByteBufCodecs.optional(GramProfile.CODEC), GramFeed::info, GramFeed::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record GramCommentEntry(long id, String name, String text, long time, boolean canDelete) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GramCommentEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GramCommentEntry::id, STR, GramCommentEntry::name, STR, GramCommentEntry::text,
                ByteBufCodecs.VAR_LONG, GramCommentEntry::time, ByteBufCodecs.BOOL, GramCommentEntry::canDelete, GramCommentEntry::new);
    }

    /** The comments under a post, plus its fresh like/comment counts ({@code post} absent = the post is gone). */
    public record GramComments(long id, java.util.Optional<GramEntry> post, List<GramCommentEntry> comments) implements CustomPacketPayload {
        public static final Type<GramComments> ID = typeOf("gram_comments");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramComments> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, GramComments::id, ByteBufCodecs.optional(GramEntry.CODEC), GramComments::post,
                GramCommentEntry.CODEC.apply(ByteBufCodecs.list(200)), GramComments::comments, GramComments::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Kind: 0 like, 1 comment, 2 follow. */
    public record GramActivityEntry(int kind, String name, long post, long photo, String text, long time, boolean fresh) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GramActivityEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, GramActivityEntry::kind, STR, GramActivityEntry::name, ByteBufCodecs.VAR_LONG, GramActivityEntry::post,
                ByteBufCodecs.VAR_LONG, GramActivityEntry::photo, STR, GramActivityEntry::text, ByteBufCodecs.VAR_LONG, GramActivityEntry::time,
                ByteBufCodecs.BOOL, GramActivityEntry::fresh, GramActivityEntry::new);
    }

    public record GramActivity(List<GramActivityEntry> list) implements CustomPacketPayload {
        public static final Type<GramActivity> ID = typeOf("gram_activity");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramActivity> CODEC = StreamCodec.composite(
                GramActivityEntry.CODEC.apply(ByteBufCodecs.list(50)), GramActivity::list, GramActivity::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** How many Blockgram activities you have not seen yet ({@code login}: also announce them). */
    public record GramNews(int count, boolean login) implements CustomPacketPayload {
        public static final Type<GramNews> ID = typeOf("gram_news");
        public static final StreamCodec<RegistryFriendlyByteBuf, GramNews> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, GramNews::count, ByteBufCodecs.BOOL, GramNews::login, GramNews::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ jobs

    /** {@code status}: see JobService. {@code dimension} is empty when the job has no place. */
    public record JobEntry(long id, String title, String body, long reward, int status, String owner, String worker,
                           boolean mine, boolean working, long changed, String dimension, net.minecraft.core.BlockPos pos) {
        public static final StreamCodec<RegistryFriendlyByteBuf, JobEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, JobEntry::id, STR, JobEntry::title, STR, JobEntry::body, ByteBufCodecs.VAR_LONG, JobEntry::reward,
                ByteBufCodecs.VAR_INT, JobEntry::status, STR, JobEntry::owner, STR, JobEntry::worker, ByteBufCodecs.BOOL, JobEntry::mine,
                ByteBufCodecs.BOOL, JobEntry::working, ByteBufCodecs.VAR_LONG, JobEntry::changed, STR, JobEntry::dimension,
                net.minecraft.core.BlockPos.STREAM_CODEC, JobEntry::pos, JobEntry::new);
    }

    public record JobData(List<JobEntry> jobs, boolean admin, int answerDays, long balance, String statusKey, String statusArg, boolean ok)
            implements CustomPacketPayload {
        public static final Type<JobData> ID = typeOf("job_data");
        public static final StreamCodec<RegistryFriendlyByteBuf, JobData> CODEC = StreamCodec.composite(
                JobEntry.CODEC.apply(ByteBufCodecs.list(200)), JobData::jobs, ByteBufCodecs.BOOL, JobData::admin,
                ByteBufCodecs.VAR_INT, JobData::answerDays, ByteBufCodecs.VAR_LONG, JobData::balance,
                STR, JobData::statusKey, STR, JobData::statusArg, ByteBufCodecs.BOOL, JobData::ok, JobData::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Sent right before the ATM opens: which items it takes and what they are worth, so the client never trusts its own config. */
    public record AtmOpening(java.util.List<nl.smartphonemod.screen.CurrencyEntry> currency) implements CustomPacketPayload {
        public static final Type<AtmOpening> ID = typeOf("atm_opening");
        public static final StreamCodec<RegistryFriendlyByteBuf, AtmOpening> CODEC =
                nl.smartphonemod.screen.CurrencyEntry.LIST_CODEC.map(AtmOpening::new, AtmOpening::currency).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Sent right before a Storage Hub opens. */
    public record StorageOpening(nl.smartphonemod.storage.StorageMenu.OpenData data) implements CustomPacketPayload {
        public static final Type<StorageOpening> ID = typeOf("storage_opening");
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageOpening> CODEC =
                nl.smartphonemod.storage.StorageMenu.OpenData.CODEC.map(StorageOpening::new, StorageOpening::data).cast();
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
