package dev.twitchpatches.extension.productivity;

import com.amazonaws.ivs.player.MediaPlayer;
import com.amazonaws.ivs.player.Quality;
import java.util.Set;

/** Switches Twitch's IVS MediaPlayer to its native audio-only rendition when available. */
final class AudioOnlyEnforcer {
    private AudioOnlyEnforcer() {
    }

    static boolean enforce(MediaPlayer active) {
        if (active == null) return false;
        try {
            Quality audioOnly = findAudioOnly(active.getQualities());
            if (audioOnly == null) return false;
            if (active.isAutoQualityMode() || !isAudioOnly(active.getQuality())) {
                active.setAutoQualityMode(false);
                active.setQuality(audioOnly);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void safePause(MediaPlayer active) {
        if (active == null) return;
        try { active.pause(); } catch (Throwable ignored) { }
    }

    static void safePlay(MediaPlayer active) {
        if (active == null) return;
        try { active.play(); } catch (Throwable ignored) { }
    }

    private static Quality findAudioOnly(Set<Quality> qualities) {
        if (qualities == null) return null;
        for (Quality quality : qualities) {
            if (isAudioOnly(quality)) return quality;
        }
        return null;
    }

    private static boolean isAudioOnly(Quality quality) {
        if (quality == null) return false;
        String name = quality.getName();
        return "audio_only".equalsIgnoreCase(name) || (quality.getWidth() == 0 && quality.getHeight() == 0);
    }
}
