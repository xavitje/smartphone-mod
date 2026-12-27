package nl.smartphonemod.client;

import nl.smartphonemod.client.hud.Notifications;
import nl.smartphonemod.client.phone.PhoneScreen;
import nl.smartphonemod.network.C2S;
import nl.smartphonemod.network.S2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Receivers run on the client thread. The client only stores what the server says and redraws. */
public final class ClientNetworking {
    private ClientNetworking() {}

    public static void register() {
        // Version handshake: having this channel tells the server we run the same protocol (see Protocol).
        net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking.registerGlobalReceiver(
                nl.smartphonemod.network.Protocol.Check.ID, (payload, ctx) -> {});
        // DISCONNECT may fire on a network thread; textures may only be released on the render thread.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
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

        ClientPlayNetworking.registerGlobalReceiver(S2C.ServerInfo.ID, (p, ctx) -> ClientPhoneState.serverInfo = p);
        ClientPlayNetworking.registerGlobalReceiver(S2C.PhoneUse.ID, (p, ctx) -> {
            if (p.state() == 0) ClientPhoneState.phoneUse.remove(p.entityId());
            else ClientPhoneState.phoneUse.put(p.entityId(), p.state());
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.WorldMapInfo.ID, (p, ctx) -> {
            var before = nl.smartphonemod.client.worldmap.WorldTiles.info;
            if (before != null && (before.admin() != p.admin() || !before.playerStructures().equals(p.playerStructures()))) {
                // rights or the admin's type list changed: fetch what we may see again
                if (before.admin() != p.admin()) nl.smartphonemod.client.worldmap.WorldTiles.clear();
                nl.smartphonemod.client.worldmap.WorldStructures.clear();
            }
            nl.smartphonemod.client.worldmap.WorldTiles.info = p;
            update(PhoneScreen.Update.WORLDMAP);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.WorldMapStructures.ID, (p, ctx) -> {
            nl.smartphonemod.client.worldmap.WorldStructures.receive(p);
            update(PhoneScreen.Update.WORLDMAP_STRUCTURES);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.WorldMapTile.ID, (p, ctx) -> nl.smartphonemod.client.worldmap.WorldTiles.receive(p));
        ClientPlayNetworking.registerGlobalReceiver(S2C.CallUpdate.ID, (p, ctx) -> nl.smartphonemod.client.call.CallClient.onUpdate(p));
        ClientPlayNetworking.registerGlobalReceiver(S2C.CallFrame.ID, (p, ctx) -> nl.smartphonemod.client.call.CallClient.onFrame(p));
        ClientPlayNetworking.registerGlobalReceiver(S2C.CallLog.ID, (p, ctx) -> nl.smartphonemod.client.call.CallClient.onLog(p));
        ClientPlayNetworking.registerGlobalReceiver(S2C.Flash.ID, (p, ctx) -> PhoneWorld.flash(p.entityId()));
        ClientPlayNetworking.registerGlobalReceiver(S2C.Typing.ID, (p, ctx) -> {
            ClientPhoneState.typing.put(p.conv(), java.util.Map.entry(p.name(), System.currentTimeMillis() + 4000));
            update(PhoneScreen.Update.THREAD_TYPING);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.ThreadRead.ID, (p, ctx) -> {
            if (PhoneScreen.visible() instanceof PhoneScreen phone && phone.isViewingThread(p.conv())) {
                ClientPlayNetworking.send(new C2S.OpenThread(p.conv()));
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.AtmBalance.ID, (p, ctx) -> {
            ClientPhoneState.balance = p.balance();
            ClientPhoneState.balanceKnown = true;
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.OpenPhone.ID, (p, ctx) -> {
            ClientPhoneState.balance = p.balance();
            ClientPhoneState.balanceKnown = true;
            ClientPhoneState.unread = p.unread();
            ClientPhoneState.gpsMode = p.gpsMode();
            if (nl.smartphonemod.client.WalkMode.active()) {
                nl.smartphonemod.client.WalkMode.expand();
            } else if (!(ctx.client().gui.screen() instanceof PhoneScreen)) {
                ctx.client().gui.setScreen(new PhoneScreen());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.BankData.ID, (p, ctx) -> {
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

        ClientPlayNetworking.registerGlobalReceiver(S2C.Contacts.ID, (p, ctx) -> {
            ClientPhoneState.contacts = p.contacts();
            ClientPhoneState.groups = p.groups();
            update(PhoneScreen.Update.CONTACTS);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.ChatThread.ID, (p, ctx) -> {
            ClientPhoneState.thread = p;
            ClientPhoneState.threads.put(p.conv(), p);
            update(PhoneScreen.Update.THREAD);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.NewMessage.ID, (p, ctx) -> {
            Minecraft client = ctx.client();
            if (PhoneScreen.visible() instanceof PhoneScreen phone && phone.isViewingThread(p.conv())) {
                // Re-open the thread: the server marks it read and sends the fresh history.
                ClientPlayNetworking.send(new C2S.OpenThread(p.conv()));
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

        ClientPlayNetworking.registerGlobalReceiver(S2C.UnreadCount.ID, (p, ctx) -> {
            ClientPhoneState.unread = p.count();
            if (p.onLogin() && p.count() > 0) {
                Notifications.post("messages", Component.translatable("smartphone.notify.offline_title"),
                        Component.translatable("smartphone.notify.offline_body", p.count()), false);
            }
            update(PhoneScreen.Update.UNREAD);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.Positions.ID, (p, ctx) -> {
            ClientPhoneState.positions = p.players();
            ClientPhoneState.positionsTime = System.currentTimeMillis();
            update(PhoneScreen.Update.POSITIONS);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.MapData.ID, (p, ctx) -> {
            ClientPhoneState.gpsMode = p.gpsMode();
            ClientPhoneState.friends = p.friends();
            ClientPhoneState.waypoints = p.waypoints();
            if (ClientPhoneState.navigationTarget > 0
                    && p.waypoints().stream().noneMatch(w -> w.id() == ClientPhoneState.navigationTarget)) {
                ClientPhoneState.navigationTarget = 0;
            }
            update(PhoneScreen.Update.MAP);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.MarketData.ID, (p, ctx) -> {
            ClientPhoneState.listings = p.listings();
            if (!p.statusKey().isEmpty()) {
                ClientPhoneState.marketStatusKey = p.statusKey();
                ClientPhoneState.marketStatusArg = p.statusArg();
                ClientPhoneState.marketStatusOk = p.ok();
                ClientPhoneState.marketStatusTime = System.currentTimeMillis();
            }
            update(PhoneScreen.Update.MARKET);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.VideoData.ID, (p, ctx) -> {
            VideoCache.receive(p.id(), p.thumb(), p.data());
            update(PhoneScreen.Update.PHOTO);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.PhotoData.ID, (p, ctx) -> {
            PhotoCache.receive(p.id(), p.jpeg());
            update(PhoneScreen.Update.PHOTO);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.GalleryData.ID, (p, ctx) -> {
            ClientPhoneState.photos = p.photos();
            ClientPhoneState.videos = p.videos();
            if (p.justTaken() != 0) ClientPhoneState.justTakenPhoto = p.justTaken();
            if (p.justRecorded() != 0) {
                VideoRecorder.stored(p.justRecorded());
                ClientPhoneState.justRecordedVideo = p.justRecorded();
            }
            update(PhoneScreen.Update.GALLERY);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.EmergencyAlert.ID, (p, ctx) -> {
            ClientPhoneState.alerts.removeIf(a -> a.alert().from().equals(p.from())
                    || System.currentTimeMillis() - a.time() > 10 * 60_000);
            ClientPhoneState.alerts.add(0, new ClientPhoneState.Alert(p, System.currentTimeMillis()));
            Notifications.post("emergency", Component.translatable("smartphone.emergency.alert_title", p.name()),
                    Component.translatable("smartphone.emergency.alert_body", p.x(), p.y(), p.z()), true);
            update(PhoneScreen.Update.ALERT);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.StorageContents.ID, (p, ctx) -> {
            if (ctx.player() != null && ctx.player().containerMenu instanceof nl.smartphonemod.storage.StorageMenu menu
                    && menu.containerId == p.containerId()) {
                menu.entries = p.entries();
                menu.linked = p.linked();
                menu.unavailable = p.unavailable();
                menu.usedSlots = p.usedSlots();
                menu.totalSlots = p.totalSlots();
                menu.contentsVersion++;
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.StorageHubs.ID, (p, ctx) -> {
            ClientPhoneState.storageHubs = p;
            update(PhoneScreen.Update.STORAGE);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.ParkourCourses.ID, (p, ctx) -> {
            ClientPhoneState.parkour = p;
            update(PhoneScreen.Update.PARKOUR);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.ParkourBoard.ID, (p, ctx) -> {
            ClientPhoneState.parkourBoard = p;
            ClientPhoneState.parkourBoards.put(p.course(), p);
            update(PhoneScreen.Update.PARKOUR);
        });

        ClientPlayNetworking.registerGlobalReceiver(S2C.CctvAccess.ID, (p, ctx) -> {
            boolean changed = ClientPhoneState.cctvView != p.view();
            ClientPhoneState.cctvView = p.view();
            ClientPhoneState.cctvManage = p.manage();
            if (changed) update(PhoneScreen.Update.CCTV);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.GramFeed.ID, (p, ctx) -> {
            nl.smartphonemod.client.phone.apps.BlockgramApp.receive(p);
            update(PhoneScreen.Update.GRAM);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.GramUsers.ID, (p, ctx) -> {
            nl.smartphonemod.client.phone.apps.BlockgramApp.receive(p);
            update(PhoneScreen.Update.GRAM);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.GramActivity.ID, (p, ctx) -> {
            nl.smartphonemod.client.phone.apps.BlockgramApp.receive(p);
            ClientPhoneState.gramNews = 0;
            update(PhoneScreen.Update.GRAM);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.GramNews.ID, (p, ctx) -> {
            ClientPhoneState.gramNews = p.count();
            if (p.login() && p.count() > 0) {
                Notifications.post("blockgram", Component.translatable("smartphone.app.blockgram"),
                        Component.translatable("smartphone.gram.notify.missed", p.count()), false, nl.smartphonemod.client.phone.apps.BlockgramApp.Activity::new);
            }
            update(PhoneScreen.Update.GRAM);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.JobData.ID, (p, ctx) -> {
            ClientPhoneState.jobs = p;
            ClientPhoneState.jobsTime = System.currentTimeMillis();
            ClientPhoneState.balance = p.balance();
            ClientPhoneState.balanceKnown = true;
            update(PhoneScreen.Update.JOBS);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.GramComments.ID, (p, ctx) -> {
            nl.smartphonemod.client.phone.apps.BlockgramApp.receive(p);
            update(PhoneScreen.Update.GRAM);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.SmartSwitches.ID, (p, ctx) -> {
            ClientPhoneState.smartSwitches = p.switches();
            update(PhoneScreen.Update.SMART);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.CctvCameras.ID, (p, ctx) -> {
            ClientPhoneState.cctvCameras = p.cameras();
            update(PhoneScreen.Update.CCTV);
        });
        ClientPlayNetworking.registerGlobalReceiver(S2C.CctvRecording.ID, (p, ctx) -> nl.smartphonemod.client.cctv.CctvView.onRecording(p));
        ClientPlayNetworking.registerGlobalReceiver(S2C.CctvViewStart.ID, (p, ctx) -> nl.smartphonemod.client.cctv.CctvView.start(p));
        ClientPlayNetworking.registerGlobalReceiver(S2C.CctvViewEnd.ID, (p, ctx) -> nl.smartphonemod.client.cctv.CctvView.end(false, false,
                p.reasonKey().isEmpty() ? null : Component.translatableWithFallback(p.reasonKey(), p.reasonFallback())));

        ClientPlayNetworking.registerGlobalReceiver(S2C.Notify.ID, (p, ctx) -> {
            Notifications.post(p);
            // Something changed server-side: refresh what's on screen.
            if (PhoneScreen.visible() instanceof PhoneScreen phone && phone.current() != null) {
                String app = phone.current().id();
                switch (p.app()) {
                    case "bank", "market" -> {
                        if (app.equals("bank") || app.equals("home")) ClientPlayNetworking.send(C2S.BankRequest.INSTANCE);
                        if (app.equals("market")) ClientPlayNetworking.send(new C2S.MarketRequest(""));
                    }
                    case "messages" -> ClientPlayNetworking.send(C2S.ContactsRequest.INSTANCE);
                    case "settings" -> ClientPlayNetworking.send(C2S.MapRequest.INSTANCE);
                    case "jobs" -> {
                        if (app.equals("jobs")) ClientPlayNetworking.send(C2S.JobList.INSTANCE);
                    }
                    case "parkour" -> {
                        if (app.equals("parkour")) ClientPlayNetworking.send(C2S.ParkourRequest.INSTANCE);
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
