package nl.smartphonemod.client;

import nl.smartphonemod.platform.Net;
import nl.smartphonemod.client.hud.Notifications;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import nl.smartphonemod.client.platform.ClientPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Receivers run on the client thread. The client only stores what the server says and redraws. */
public final class ClientNetworking {
    private ClientNetworking() {}

    public static void register() {
        // DISCONNECT may fire on a network thread; textures may only be released on the render thread.
        ClientPlatform.DISCONNECT.register(client -> client.execute(() -> {
            ClientPhoneState.reset();
            nl.smartphonemod.client.cctv.CctvView.reset();
            nl.smartphonemod.client.call.CallClient.reset();
            ClientPhoneState.smartSwitches = null;
            nl.smartphonemod.client.phone.apps.BlockgramApp.reset();
            ClientPhoneState.flashlight = false;
            nl.smartphonemod.client.call.CallClient.log = java.util.List.of();
            PhotoCache.clear();
            VideoCache.clear();
            nl.smartphonemod.client.worldmap.WorldTiles.clear();
            nl.smartphonemod.client.worldmap.WorldStructures.clear();
        }));

        Net.onClient(S2C.AtmOpening.ID, p -> nl.smartphonemod.registry.ModMenus.atmOpening = p.currency());
        Net.onClient(S2C.StorageOpening.ID, p -> nl.smartphonemod.registry.ModMenus.storageOpening = p.data());
        Net.onClient(S2C.ServerInfo.ID, p -> ClientPhoneState.serverInfo = p);
        Net.onClient(S2C.PhoneUse.ID, p -> {
            if (p.state() == 0) ClientPhoneState.phoneUse.remove(p.entityId());
            else ClientPhoneState.phoneUse.put(p.entityId(), p.state());
        });
        Net.onClient(S2C.WorldMapInfo.ID, p -> {
            var before = nl.smartphonemod.client.worldmap.WorldTiles.info;
            if (before != null && (before.admin() != p.admin() || !before.playerStructures().equals(p.playerStructures()))) {
                // rights or the admin's type list changed: fetch what we may see again
                if (before.admin() != p.admin()) nl.smartphonemod.client.worldmap.WorldTiles.clear();
                nl.smartphonemod.client.worldmap.WorldStructures.clear();
            }
            nl.smartphonemod.client.worldmap.WorldTiles.info = p;
            update(PhoneScreen.Update.WORLDMAP);
        });
        Net.onClient(S2C.WorldMapStructures.ID, p -> {
            nl.smartphonemod.client.worldmap.WorldStructures.receive(p);
            update(PhoneScreen.Update.WORLDMAP_STRUCTURES);
        });
        Net.onClient(S2C.WorldMapTile.ID, p -> nl.smartphonemod.client.worldmap.WorldTiles.receive(p));
        Net.onClient(S2C.CallUpdate.ID, p -> nl.smartphonemod.client.call.CallClient.onUpdate(p));
        Net.onClient(S2C.CallFrame.ID, p -> nl.smartphonemod.client.call.CallClient.onFrame(p));
        Net.onClient(S2C.CallLog.ID, p -> nl.smartphonemod.client.call.CallClient.onLog(p));
        Net.onClient(S2C.Flash.ID, p -> PhoneWorld.flash(p.entityId()));
        Net.onClient(S2C.Typing.ID, p -> {
            ClientPhoneState.typing.put(p.conv(), java.util.Map.entry(p.name(), System.currentTimeMillis() + 4000));
            update(PhoneScreen.Update.THREAD_TYPING);
        });
        Net.onClient(S2C.ThreadRead.ID, p -> {
            if (PhoneScreen.visible() instanceof PhoneScreen phone && phone.isViewingThread(p.conv())) {
                ClientPlatform.send(new C2S.OpenThread(p.conv()));
            }
        });
        Net.onClient(S2C.AtmBalance.ID, p -> {
            ClientPhoneState.balance = p.balance();
            ClientPhoneState.balanceKnown = true;
        });

        Net.onClient(S2C.OpenPhone.ID, p -> {
            ClientPhoneState.balance = p.balance();
            ClientPhoneState.balanceKnown = true;
            ClientPhoneState.unread = p.unread();
            ClientPhoneState.gpsMode = p.gpsMode();
            if (nl.smartphonemod.client.WalkMode.active()) {
                nl.smartphonemod.client.WalkMode.expand();
            } else if (!(Minecraft.getInstance().gui.screen() instanceof PhoneScreen)) {
                Minecraft.getInstance().gui.setScreen(new PhoneScreen());
            }
        });

        Net.onClient(S2C.BankData.ID, p -> {
            ClientPhoneState.balance = p.balance();
            ClientPhoneState.balanceKnown = true;
            ClientPhoneState.history = p.history();
            ClientPhoneState.requests = p.requests();
            ClientPhoneState.orders = p.orders();
            if (!p.statusKey().isEmpty()) {
                ClientPhoneState.statusKey = p.statusKey();
                ClientPhoneState.statusArg = p.statusArg();
                ClientPhoneState.statusOk = p.ok();
                ClientPhoneState.statusTime = System.currentTimeMillis();
            }
            update(PhoneScreen.Update.BANK);
        });

        Net.onClient(S2C.Contacts.ID, p -> {
            ClientPhoneState.contacts = p.contacts();
            ClientPhoneState.groups = p.groups();
            update(PhoneScreen.Update.CONTACTS);
        });

        Net.onClient(S2C.ChatThread.ID, p -> {
            ClientPhoneState.thread = p;
            ClientPhoneState.threads.put(p.conv(), p);
            update(PhoneScreen.Update.THREAD);
        });

        Net.onClient(S2C.NewMessage.ID, p -> {
            Minecraft client = Minecraft.getInstance();
            if (PhoneScreen.visible() instanceof PhoneScreen phone && phone.isViewingThread(p.conv())) {
                // Re-open the thread: the server marks it read and sends the fresh history.
                ClientPlatform.send(new C2S.OpenThread(p.conv()));
                return;
            }
            ClientPhoneState.unread++;
            Component title = p.conv().isGroup()
                    ? Component.translatable("smartphone.notify.group_message", p.fromName(), p.groupName())
                    : Component.literal(p.fromName());
            Component body = p.photo() && p.body().isEmpty()
                    ? Component.translatable("smartphone.messages.photo")
                    : Component.literal((p.photo() ? "📷 " : "") + p.body());
            nl.smartphonemod.network.Conv conv = p.conv();
            String chatTitle = conv.isGroup() ? p.groupName() : p.fromName();
            Notifications.post("messages", title, body, false, () -> new nl.smartphonemod.client.phone.apps.ChatApp(conv, chatTitle));
            update(PhoneScreen.Update.NEW_MESSAGE);
        });

        Net.onClient(S2C.UnreadCount.ID, p -> {
            ClientPhoneState.unread = p.count();
            if (p.onLogin() && p.count() > 0) {
                Notifications.post("messages", Component.translatable("smartphone.notify.offline_title"),
                        Component.translatable("smartphone.notify.offline_body", p.count()), false);
            }
            update(PhoneScreen.Update.UNREAD);
        });

        Net.onClient(S2C.Positions.ID, p -> {
            ClientPhoneState.positions = p.players();
            ClientPhoneState.positionsTime = System.currentTimeMillis();
            update(PhoneScreen.Update.POSITIONS);
        });

        Net.onClient(S2C.MapData.ID, p -> {
            ClientPhoneState.gpsMode = p.gpsMode();
            ClientPhoneState.friends = p.friends();
            ClientPhoneState.waypoints = p.waypoints();
            if (ClientPhoneState.navigationTarget > 0
                    && p.waypoints().stream().noneMatch(w -> w.id() == ClientPhoneState.navigationTarget)) {
                ClientPhoneState.navigationTarget = 0;
            }
            update(PhoneScreen.Update.MAP);
        });

        Net.onClient(S2C.MarketData.ID, p -> {
            ClientPhoneState.listings = p.listings();
            if (!p.statusKey().isEmpty()) {
                ClientPhoneState.marketStatusKey = p.statusKey();
                ClientPhoneState.marketStatusArg = p.statusArg();
                ClientPhoneState.marketStatusOk = p.ok();
                ClientPhoneState.marketStatusTime = System.currentTimeMillis();
            }
            update(PhoneScreen.Update.MARKET);
        });

        Net.onClient(S2C.VideoData.ID, p -> {
            VideoCache.receive(p.id(), p.thumb(), p.data());
            update(PhoneScreen.Update.PHOTO);
        });
        Net.onClient(S2C.PhotoData.ID, p -> {
            PhotoCache.receive(p.id(), p.jpeg());
            update(PhoneScreen.Update.PHOTO);
        });

        Net.onClient(S2C.GalleryData.ID, p -> {
            ClientPhoneState.photos = p.photos();
            ClientPhoneState.videos = p.videos();
            if (p.justTaken() != 0) ClientPhoneState.justTakenPhoto = p.justTaken();
            if (p.justRecorded() != 0) {
                VideoRecorder.stored(p.justRecorded());
                ClientPhoneState.justRecordedVideo = p.justRecorded();
            }
            update(PhoneScreen.Update.GALLERY);
        });

        Net.onClient(S2C.EmergencyAlert.ID, p -> {
            ClientPhoneState.alerts.removeIf(a -> a.alert().from().equals(p.from())
                    || System.currentTimeMillis() - a.time() > 10 * 60_000);
            ClientPhoneState.alerts.add(0, new ClientPhoneState.Alert(p, System.currentTimeMillis()));
            Notifications.post("emergency", Component.translatable("smartphone.emergency.alert_title", p.name()),
                    Component.translatable("smartphone.emergency.alert_body", p.x(), p.y(), p.z()), true);
            update(PhoneScreen.Update.ALERT);
        });

        Net.onClient(S2C.StorageContents.ID, p -> {
            if (Minecraft.getInstance().player != null && Minecraft.getInstance().player.containerMenu instanceof nl.smartphonemod.storage.StorageMenu menu
                    && menu.containerId == p.containerId()) {
                menu.entries = p.entries();
                menu.linked = p.linked();
                menu.unavailable = p.unavailable();
                menu.usedSlots = p.usedSlots();
                menu.totalSlots = p.totalSlots();
                menu.contentsVersion++;
            }
        });

        Net.onClient(S2C.StorageHubs.ID, p -> {
            ClientPhoneState.storageHubs = p;
            update(PhoneScreen.Update.STORAGE);
        });

        Net.onClient(S2C.ParkourCourses.ID, p -> {
            ClientPhoneState.parkour = p;
            update(PhoneScreen.Update.PARKOUR);
        });

        Net.onClient(S2C.ParkourBoard.ID, p -> {
            ClientPhoneState.parkourBoard = p;
            ClientPhoneState.parkourBoards.put(p.course(), p);
            update(PhoneScreen.Update.PARKOUR);
        });

        Net.onClient(S2C.CctvAccess.ID, p -> {
            boolean changed = ClientPhoneState.cctvView != p.view();
            ClientPhoneState.cctvView = p.view();
            ClientPhoneState.cctvManage = p.manage();
            if (changed) update(PhoneScreen.Update.CCTV);
        });
        Net.onClient(S2C.GramFeed.ID, p -> {
            nl.smartphonemod.client.phone.apps.BlockgramApp.receive(p);
            update(PhoneScreen.Update.GRAM);
        });
        Net.onClient(S2C.GramUsers.ID, p -> {
            nl.smartphonemod.client.phone.apps.BlockgramApp.receive(p);
            update(PhoneScreen.Update.GRAM);
        });
        Net.onClient(S2C.GramActivity.ID, p -> {
            nl.smartphonemod.client.phone.apps.BlockgramApp.receive(p);
            ClientPhoneState.gramNews = 0;
            update(PhoneScreen.Update.GRAM);
        });
        Net.onClient(S2C.GramNews.ID, p -> {
            ClientPhoneState.gramNews = p.count();
            if (p.login() && p.count() > 0) {
                Notifications.post("blockgram", Component.translatable("smartphone.app.blockgram"),
                        Component.translatable("smartphone.gram.notify.missed", p.count()), false, nl.smartphonemod.client.phone.apps.BlockgramApp.Activity::new);
            }
            update(PhoneScreen.Update.GRAM);
        });
        Net.onClient(S2C.JobData.ID, p -> {
            ClientPhoneState.jobs = p;
            ClientPhoneState.jobsTime = System.currentTimeMillis();
            ClientPhoneState.balance = p.balance();
            ClientPhoneState.balanceKnown = true;
            update(PhoneScreen.Update.JOBS);
        });
        Net.onClient(S2C.GramComments.ID, p -> {
            nl.smartphonemod.client.phone.apps.BlockgramApp.receive(p);
            update(PhoneScreen.Update.GRAM);
        });
        Net.onClient(S2C.SmartSwitches.ID, p -> {
            ClientPhoneState.smartSwitches = p.switches();
            update(PhoneScreen.Update.SMART);
        });
        Net.onClient(S2C.CctvCameras.ID, p -> {
            ClientPhoneState.cctvCameras = p.cameras();
            update(PhoneScreen.Update.CCTV);
        });
        Net.onClient(S2C.CctvRecording.ID, p -> nl.smartphonemod.client.cctv.CctvView.onRecording(p));
        Net.onClient(S2C.CctvViewStart.ID, p -> nl.smartphonemod.client.cctv.CctvView.start(p));
        Net.onClient(S2C.CctvViewEnd.ID, p -> nl.smartphonemod.client.cctv.CctvView.end(false, false,
                p.reasonKey().isEmpty() ? null : Component.translatableWithFallback(p.reasonKey(), p.reasonFallback())));

        Net.onClient(S2C.Notify.ID, p -> {
            Notifications.post(p);
            // Something changed server-side: refresh what's on screen.
            if (PhoneScreen.visible() instanceof PhoneScreen phone && phone.current() != null) {
                String app = phone.current().id();
                switch (p.app()) {
                    case "bank", "market" -> {
                        if (app.equals("bank") || app.equals("home")) ClientPlatform.send(C2S.BankRequest.INSTANCE);
                        if (app.equals("market")) ClientPlatform.send(new C2S.MarketRequest(""));
                    }
                    case "messages" -> ClientPlatform.send(C2S.ContactsRequest.INSTANCE);
                    case "settings" -> ClientPlatform.send(C2S.MapRequest.INSTANCE);
                    case "jobs" -> {
                        if (app.equals("jobs")) ClientPlatform.send(C2S.JobList.INSTANCE);
                    }
                    case "parkour" -> {
                        if (app.equals("parkour")) ClientPlatform.send(C2S.ParkourRequest.INSTANCE);
                    }
                    default -> {}
                }
            }
        });
    }

    private static void update(PhoneScreen.Update update) {
        PhoneScreen phone = PhoneScreen.visible();
        if (phone != null) phone.onUpdate(update);
    }
}
