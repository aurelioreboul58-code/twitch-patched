package dev.twitchpatches.extension.productivity;

import java.time.DayOfWeek;
import java.time.LocalDateTime;

final class ViewingPolicy {
    static final long LOWEST_VIDEO_MS = 30L * 60_000L;
    static final long AUDIO_ONLY_MS = 35L * 60_000L;
    static final long STOP_MS = 40L * 60_000L;

    enum Stage { ALLOWED, LOWEST_VIDEO, AUDIO_ONLY, STOPPED }

    private ViewingPolicy() { }

    static Stage stage(LocalDateTime now, long watchedMillis) {
        DayOfWeek day = now.getDayOfWeek();
        if (day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY) return Stage.STOPPED;
        int hour = now.getHour();
        if (hour < 6 || hour >= 23) return Stage.STOPPED;
        if (watchedMillis >= STOP_MS) return Stage.STOPPED;
        if (watchedMillis >= AUDIO_ONLY_MS) return Stage.AUDIO_ONLY;
        if (watchedMillis >= LOWEST_VIDEO_MS) return Stage.LOWEST_VIDEO;
        return Stage.ALLOWED;
    }
}
