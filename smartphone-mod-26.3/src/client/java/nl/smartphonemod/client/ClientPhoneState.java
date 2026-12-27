package nl.smartphonemod.client;

import nl.smartphonemod.network.S2C;

import java.util.ArrayList;
import java.util.List;

/**
 * What the client currently knows. Everything here comes from the server; the UI only reads it.
 */
public final class ClientPhoneState {
    public static S2C.ServerInfo serverInfo = new S2C.ServerInfo(0, 0, 0, 0, true, 256);

    public static long balance;
    /** Whether {@link #balance} came from the server this session (the ATM screen shows "···" until then). */
    public static boolean balanceKnown;
    public static int unread;
    public static int gpsMode = 2;

    public static List<S2C.TxEntry> history = List.of();
    public static List<S2C.RequestEntry> requests = List.of();
    public static List<S2C.OrderEntry> orders = List.of();
    public static String statusKey = "";
    public static String statusArg = "";
    public static boolean statusOk = true;
    public static long statusTime;

    /** null until the server answered the first contacts request. */
    public static List<S2C.ContactEntry> contacts;
    public static List<S2C.GroupEntry> groups = List.of();
    public static S2C.ChatThread thread;
    /** Recently opened conversations, so a chat shows its messages instantly while the server sends fresh ones. */
    public static final java.util.Map<nl.smartphonemod.network.Conv, S2C.ChatThread> threads = new java.util.LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<nl.smartphonemod.network.Conv, S2C.ChatThread> e) {
            return size() > 20;
        }
    };
    /** Who is typing where, and until when (client clock). */
    public static final java.util.Map<nl.smartphonemod.network.Conv, java.util.Map.Entry<String, Long>> typing = new java.util.HashMap<>();
    /** A place to navigate to that is not one of your waypoints (a location shared in a chat); id -1. */
    public static S2C.WaypointEntry adhocTarget;
    /** Last leaderboard per course. */
    public static final java.util.Map<String, S2C.ParkourBoard> parkourBoards = new java.util.HashMap<>();

    public static List<S2C.PlayerPos> positions = List.of();
    public static long positionsTime;
    public static List<S2C.FriendEntry> friends = List.of();
    public static List<S2C.WaypointEntry> waypoints = List.of();
    /** Waypoint the HUD compass points to (0 = none). */
    public static long navigationTarget;
    /** Other players using their phone (entity id -> 1 = phone open, 2 = camera), for the lit screen and pose. */
    public static final java.util.Map<Integer, Integer> phoneUse = new java.util.HashMap<>();

    public static List<S2C.ListingEntry> listings = List.of();
    public static String marketStatusKey = "";
    public static String marketStatusArg = "";
    public static boolean marketStatusOk = true;
    public static long marketStatusTime;

    /** Jobs app (null until asked), and when its status line came in. */
    public static S2C.JobData jobs;
    public static long jobsTime;

    public static void jobsError(String key) {
        S2C.JobData d = jobs;
        jobs = d == null ? new S2C.JobData(List.of(), false, 3, balance, key, "", false)
                : new S2C.JobData(d.jobs(), d.admin(), d.answerDays(), d.balance(), key, "", false);
        jobsTime = System.currentTimeMillis();
    }

    /** Blockgram likes, comments and followers you have not seen yet. */
    public static int gramNews;

    public static List<Long> photos = List.of();
    public static long justTakenPhoto;
    public static List<S2C.VideoEntry> videos = List.of();
    public static long justRecordedVideo;

    /** null until the server answered the Storage app's first request. */
    public static S2C.StorageHubs storageHubs;

    public static S2C.ParkourCourses parkour;
    public static S2C.ParkourBoard parkourBoard;

    /** CCTV permissions (the app is hidden without view). */
    public static boolean cctvView, cctvManage;
    public static List<S2C.CctvCamera> cctvCameras;
    /** Smart home switches you can see (null until asked); flashlight on (this client asked for it). */
    public static List<S2C.SmartEntry> smartSwitches;
    public static boolean flashlight;

    /** Recent 112 alerts, shown on the map for a few minutes. */
    public static final List<Alert> alerts = new ArrayList<>();

    public record Alert(S2C.EmergencyAlert alert, long time) {}

    private ClientPhoneState() {}

    public static Object[] args(String joined) {
        return joined == null || joined.isEmpty() ? new Object[0] : (Object[]) joined.split("\\|");
    }

    public static void reset() {
        phoneUse.clear();
        balance = 0;
        balanceKnown = false;
        unread = 0;
        gpsMode = 2;
        history = List.of();
        requests = List.of();
        orders = List.of();
        statusKey = "";
        statusArg = "";
        contacts = null;
        groups = List.of();
        thread = null;
        threads.clear();
        typing.clear();
        adhocTarget = null;
        parkourBoards.clear();
        positions = List.of();
        friends = List.of();
        waypoints = List.of();
        navigationTarget = 0;
        listings = List.of();
        marketStatusKey = "";
        jobs = null;
        gramNews = 0;
        photos = List.of();
        justTakenPhoto = 0;
        storageHubs = null;
        parkour = null;
        parkourBoard = null;
        cctvView = false;
        cctvManage = false;
        cctvCameras = null;
        alerts.clear();
    }
}
