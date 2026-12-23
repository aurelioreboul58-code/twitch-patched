package dev.twitchpatches.extension.productivity;

import android.content.SharedPreferences;
import java.time.ZonedDateTime;

/** Persists daily watched foreground playback time and permanent guard lock in SharedPreferences. */
final class DailyWatchStore {
    private final SharedPreferences preferences;
    private String watchedDay = "";
    private long watchedMillis;
    private boolean audioOnlyAnnounced;

    DailyWatchStore(SharedPreferences preferences) {
        this.preferences = preferences;
    }

    boolean isEnabled() {
        return preferences.getBoolean("enabled", false);
    }

    void lockEnabled() {
        preferences.edit().putBoolean("enabled", true).putBoolean("locked", true).commit();
    }

    boolean syncDay(ZonedDateTime parisNow) {
        String today = parisNow.toLocalDate().toString();
        if (today.equals(watchedDay)) return false;
        watchedDay = today;
        watchedMillis = 0L;
        audioOnlyAnnounced = false;
        if (today.equals(preferences.getString("watched_day", ""))) {
            watchedMillis = Math.max(0L, preferences.getLong("watched_ms", 0L));
            audioOnlyAnnounced = preferences.getBoolean("audio_only_announced", false);
        } else {
            save(true);
        }
        return true;
    }

    long watchedMillis() {
        return watchedMillis;
    }

    void addWatched(long deltaMillis) {
        if (deltaMillis <= 0L) return;
        watchedMillis += deltaMillis;
        save(false);
    }

    boolean markAudioOnlyAnnounced() {
        if (audioOnlyAnnounced) return false;
        audioOnlyAnnounced = true;
        save(false);
        return true;
    }

    private void save(boolean synchronous) {
        SharedPreferences.Editor editor = preferences.edit()
                .putString("watched_day", watchedDay)
                .putLong("watched_ms", watchedMillis)
                .putBoolean("audio_only_announced", audioOnlyAnnounced);
        if (synchronous) editor.commit();
        else editor.apply();
    }
}
