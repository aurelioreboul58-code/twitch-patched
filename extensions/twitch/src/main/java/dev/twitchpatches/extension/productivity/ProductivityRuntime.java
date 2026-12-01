package dev.twitchpatches.extension.productivity;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;
import com.amazonaws.ivs.player.MediaPlayer;
import dev.twitchpatches.extension.settings.PatchSettings;
import java.lang.ref.WeakReference;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;

/** Permanent Twitch guard whose actual stream playback time is earned through phone-off periods. */
public final class ProductivityRuntime {
    private static final long TICK_MS = 1_000L;
    private static final long MAX_TICK_ELAPSED_MS = 2_000L;
    private static final long FIVE_MINUTES_MS = 5L * 60L * 1_000L;
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static volatile ProductivityRuntime instance;

    private final Application application;
    private final SharedPreferences preferences;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WeakReference<MediaPlayer> player = new WeakReference<>(null);
    private boolean enabled;
    private boolean playing;
    private boolean appVisible;
    private long remainingMillis;
    private long lastElapsed;
    private String quotaDay;
    private Set<String> grantedPeriods = new HashSet<>();
    private boolean warningSent;
    private boolean quotaFinishedAnnounced;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            synchronized (ProductivityRuntime.this) {
                if (!enabled || !playing) return;
                update(SystemClock.elapsedRealtime());
                if (enabled && playing) main.postDelayed(this, TICK_MS);
            }
        }
    };

    private ProductivityRuntime(Application application) {
        this.application = application;
        preferences = application.getSharedPreferences("twitch_patches_productivity", 0);
        enabled = preferences.getBoolean("enabled", false);
        quotaDay = preferences.getString("quota_day", "");
        loadForToday();
    }

    public static synchronized void initialize(Application application) {
        if (instance != null) return;
        instance = new ProductivityRuntime(application);
        PatchSettings.register(new ProductivitySetting());
        ProductivityWall.initialize(application);
    }

    public static void state(MediaPlayer player, boolean isPlaying) {
        ProductivityRuntime runtime = instance;
        if (runtime != null) runtime.observe(player, isPlaying);
    }

    public static void release(MediaPlayer player) {
        ProductivityRuntime runtime = instance;
        if (runtime != null) runtime.releasePlayer(player);
    }

    static boolean enabled() {
        ProductivityRuntime runtime = instance;
        return runtime != null && runtime.enabled;
    }

    static boolean shouldBlockApplication() {
        ProductivityRuntime runtime = instance;
        if (runtime == null || !runtime.enabled) return false;
        synchronized (runtime) {
            runtime.loadForToday();
            return runtime.remainingMillis <= 0;
        }
    }

    static void activate() {
        ProductivityRuntime runtime = instance;
        if (runtime == null || runtime.enabled) return;
        synchronized (runtime) {
            runtime.enabled = true;
            runtime.loadForToday();
            runtime.preferences.edit().putBoolean("enabled", true).putBoolean("locked", true).commit();
        }
        ProductivityWall.refreshAll();
    }

    static void appVisibilityChanged(boolean visible) {
        ProductivityRuntime runtime = instance;
        if (runtime == null) return;
        synchronized (runtime) {
            runtime.appVisible = visible;
            runtime.lastElapsed = 0L;
        }
    }

    static boolean grantQuota(String periodId, long creditMillis) {
        ProductivityRuntime runtime = instance;
        if (runtime == null || !runtime.enabled || periodId == null || periodId.isEmpty() || creditMillis <= 0) return false;
        synchronized (runtime) {
            runtime.loadForToday();
            if (!runtime.grantedPeriods.add(periodId)) return false;
            runtime.remainingMillis += creditMillis;
            if (runtime.remainingMillis > FIVE_MINUTES_MS) {
                runtime.warningSent = false;
                runtime.quotaFinishedAnnounced = false;
            }
            runtime.persist(true);
        }
        ProductivityWall.refreshAll();
        return true;
    }

    private synchronized void observe(MediaPlayer next, boolean isPlaying) {
        if (!enabled || next == null) return;
        long now = SystemClock.elapsedRealtime();
        updateElapsed(now);
        player = new WeakReference<>(next);
        playing = isPlaying;
        lastElapsed = now;
        apply();
        scheduleTick();
    }

    private synchronized void releasePlayer(MediaPlayer released) {
        if (player.get() != released) return;
        updateElapsed(SystemClock.elapsedRealtime());
        player.clear();
        playing = false;
        lastElapsed = 0L;
        main.removeCallbacks(ticker);
    }

    private void update(long now) {
        updateElapsed(now);
        apply();
    }

    private void updateElapsed(long now) {
        loadForToday();
        if (playing && appVisible && lastElapsed > 0L && now > lastElapsed && remainingMillis > 0) {
            long elapsed = Math.min(MAX_TICK_ELAPSED_MS, now - lastElapsed);
            remainingMillis = Math.max(0, remainingMillis - elapsed);
            if (remainingMillis > 0 && remainingMillis <= FIVE_MINUTES_MS && !warningSent) {
                warningSent = true;
                main.post(() -> Toast.makeText(application, "Il reste cinq minutes de visionnage Twitch", Toast.LENGTH_LONG).show());
            }
            persist(false);
        }
        lastElapsed = now;
    }

    private void loadForToday() {
        String today = LocalDate.now(PARIS).toString();
        if (today.equals(quotaDay)) return;
        quotaDay = today;
        remainingMillis = 0L;
        warningSent = false;
        quotaFinishedAnnounced = false;
        grantedPeriods = new HashSet<>();
        if (today.equals(preferences.getString("quota_day", ""))) {
            remainingMillis = Math.max(0L, preferences.getLong("quota_remaining_ms", 0L));
            Set<String> stored = preferences.getStringSet("quota_granted_periods", Set.of());
            grantedPeriods = stored == null ? new HashSet<>() : new HashSet<>(stored);
            warningSent = preferences.getBoolean("quota_warning_sent", false);
        } else {
            persist(true);
        }
    }

    private void apply() {
        if (remainingMillis > 0) return;
        MediaPlayer active = player.get();
        if (active != null) {
            active.pause();
            playing = false;
            main.removeCallbacks(ticker);
        }
        ProductivityWall.refreshAll();
        if (!quotaFinishedAnnounced) {
            quotaFinishedAnnounced = true;
            main.post(() -> Toast.makeText(application, "Le quota de visionnage Twitch est terminé", Toast.LENGTH_LONG).show());
        }
    }

    private void scheduleTick() {
        main.removeCallbacks(ticker);
        if (enabled && playing) main.postDelayed(ticker, TICK_MS);
    }

    private void persist(boolean synchronous) {
        SharedPreferences.Editor editor = preferences.edit()
                .putString("quota_day", quotaDay)
                .putLong("quota_remaining_ms", remainingMillis)
                .putStringSet("quota_granted_periods", new HashSet<>(grantedPeriods))
                .putBoolean("quota_warning_sent", warningSent);
        if (synchronous) editor.commit();
        else editor.apply();
    }
}
