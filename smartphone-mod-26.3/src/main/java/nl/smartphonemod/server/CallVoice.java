package nl.smartphonemod.server;

import java.util.UUID;

/**
 * Sound for calls. Filled in by the Simple Voice Chat plugin when that mod is on the server (see
 * nl.smartphonemod.compat.VoiceChatPlugin); without it calls have no sound and nothing here is used.
 */
public interface CallVoice {
    /** Puts both players in a private voice group. Returns true when both of them can hear each other. */
    boolean connect(long call, UUID a, String aName, UUID b, String bName);

    /** Takes them out again (back into the group they were in before, if it still exists). */
    void disconnect(long call);

    /** Whether this player has voice chat installed and connected. */
    boolean hasVoice(UUID player);

    final class Holder {
        static volatile CallVoice instance;

        private Holder() {}

        public static void set(CallVoice voice) {
            instance = voice;
        }

        public static CallVoice get() {
            return instance;
        }
    }
}
