package nl.smartphonemod.compat;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.config.SmartphoneConfig;
import nl.smartphonemod.server.CallVoice;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Simple Voice Chat plugin (only loaded when that mod is installed): a call puts both players in a hidden voice group
 * of their own, so they hear each other wherever they are. Afterwards they go back to the group they were in.
 */
// Fabric finds this class through fabric.mod.json, NeoForge through this annotation.
@de.maxhenkel.voicechat.api.ForgeVoicechatPlugin
public final class VoiceChatPlugin implements VoicechatPlugin {
    @Override
    public String getPluginId() {
        return SmartphoneMod.MOD_ID;
    }

    @Override
    public void registerEvents(EventRegistration events) {
        events.registerEvent(VoicechatServerStartedEvent.class, e -> {
            CallVoice.Holder.set(new Voice(e.getVoicechat()));
            SmartphoneMod.LOGGER.info("Smartphone calls: sound through Simple Voice Chat");
        });
        events.registerEvent(VoicechatServerStoppedEvent.class, e -> CallVoice.Holder.set(null));
    }

    private static final class Voice implements CallVoice {
        private final VoicechatServerApi api;
        private final Map<Long, Session> sessions = new HashMap<>();

        private record Session(UUID group, UUID a, UUID b, UUID aBefore, UUID bBefore) {}

        Voice(VoicechatServerApi api) {
            this.api = api;
        }

        @Override
        public synchronized boolean connect(long call, UUID a, String aName, UUID b, String bName) {
            disconnect(call);
            VoicechatConnection ca = api.getConnectionOf(a), cb = api.getConnectionOf(b);
            if (ca == null || cb == null) return false;
            Group group = api.groupBuilder()
                    .setName("☎ " + aName + " & " + bName)
                    .setPassword(UUID.randomUUID().toString())
                    .setPersistent(false)
                    .setHidden(true)
                    .setType(SmartphoneConfig.get().callVoiceNearby ? Group.Type.OPEN : Group.Type.ISOLATED)
                    .build();
            UUID aBefore = ca.isInGroup() ? ca.getGroup().getId() : null;
            UUID bBefore = cb.isInGroup() ? cb.getGroup().getId() : null;
            ca.setGroup(group);
            cb.setGroup(group);
            sessions.put(call, new Session(group.getId(), a, b, aBefore, bBefore));
            return usable(ca) && usable(cb);
        }

        @Override
        public synchronized void disconnect(long call) {
            Session s = sessions.remove(call);
            if (s == null) return;
            restore(s.a(), s.aBefore(), s.group());
            restore(s.b(), s.bBefore(), s.group());
            api.removeGroup(s.group());
        }

        private void restore(UUID player, UUID before, UUID callGroup) {
            VoicechatConnection c = api.getConnectionOf(player);
            if (c == null || !c.isInGroup() || !c.getGroup().getId().equals(callGroup)) return; // already left it themselves
            Group old = before == null ? null : api.getGroup(before);
            c.setGroup(old);
        }

        @Override
        public boolean hasVoice(UUID player) {
            VoicechatConnection c = api.getConnectionOf(player);
            return c != null && usable(c);
        }

        private static boolean usable(VoicechatConnection c) {
            return c.isInstalled() && c.isConnected() && !c.isDisabled();
        }
    }
}
