package dev.twitchpatches.extension.productivity;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;
import com.amazonaws.ivs.player.MediaPlayer;
import com.amazonaws.ivs.player.Quality;
import dev.twitchpatches.extension.settings.PatchSettings;
import java.lang.ref.WeakReference;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

public final class ProductivityRuntime {
    private static final String TAG = "TwitchProductivity";
    private static final long TICK_MS = 1_000L;
    private static volatile ProductivityRuntime instance;

    private final Application application;
    private final SharedPreferences preferences;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WeakReference<MediaPlayer> player = new WeakReference<>(null);
    private boolean enabled;
    private boolean playing;
    private long watchedMillis;
    private long lastElapsed;
    private String watchedDay;
    private ViewingPolicy.Stage appliedStage = ViewingPolicy.Stage.ALLOWED;
    private boolean changedQuality;
    private boolean qualityWasAuto;
    private String qualityBeforePolicy;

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
        watchedDay = preferences.getString("watched_day", LocalDate.now().toString());
        watchedMillis = Math.max(0L, preferences.getLong("watched_ms", 0L));
    }

    public static synchronized void initialize(Application application) {
        if (instance != null) return;
        instance = new ProductivityRuntime(application);
        PatchSettings.register(new ProductivitySetting());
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

    static void activate() {
        ProductivityRuntime runtime = instance;
        if (runtime == null || runtime.enabled) return;
        synchronized (runtime) {
            runtime.enabled = true;
            runtime.preferences.edit().putBoolean("enabled", true).putBoolean("locked", true).apply();
            runtime.lastElapsed = SystemClock.elapsedRealtime();
            runtime.update(runtime.lastElapsed);
        }
    }

    private synchronized void observe(MediaPlayer next, boolean isPlaying) {
        if (!enabled || next == null) return;
        long now = SystemClock.elapsedRealtime();
        updateElapsed(now);
        MediaPlayer current = player.get();
        if (current != next) clearQualityMemory();
        player = new WeakReference<>(next);
        playing = isPlaying;
        lastElapsed = now;
        apply(now);
        scheduleTick();
    }

    private synchronized void releasePlayer(MediaPlayer released) {
        if (player.get() != released) return;
        updateElapsed(SystemClock.elapsedRealtime());
        player.clear();
        playing = false;
        lastElapsed = 0L;
        clearQualityMemory();
        main.removeCallbacks(ticker);
    }

    private void update(long now) {
        updateElapsed(now);
        apply(now);
    }

    private void updateElapsed(long now) {
        resetForNewDay();
        if (playing && lastElapsed > 0L && now > lastElapsed) {
            watchedMillis += now - lastElapsed;
            persistUsage();
        }
        lastElapsed = now;
    }

    private void resetForNewDay() {
        String today = LocalDate.now().toString();
        if (today.equals(watchedDay)) return;
        watchedDay = today;
        watchedMillis = 0L;
        persistUsage();
    }

    private void apply(long now) {
        ViewingPolicy.Stage stage = ViewingPolicy.stage(LocalDateTime.now(), watchedMillis);
        ViewingPolicy.Stage previous = appliedStage;
        appliedStage = stage;
        MediaPlayer active = player.get();
        if (active == null) return;
        if (stage != previous) announce(stage);
        try {
            if (stage == ViewingPolicy.Stage.STOPPED) {
                active.pause();
                playing = false;
                main.removeCallbacks(ticker);
            } else if (stage == ViewingPolicy.Stage.AUDIO_ONLY) {
                forceQuality(active, audioOnly(active));
            } else if (stage == ViewingPolicy.Stage.LOWEST_VIDEO) {
                forceQuality(active, lowestVideo(active));
            } else {
                restoreQuality(active);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not apply viewing limit", error);
        }
    }

    private void scheduleTick() {
        main.removeCallbacks(ticker);
        if (enabled && playing) main.postDelayed(ticker, TICK_MS);
    }

    private void forceQuality(MediaPlayer active, Quality target) {
        if (target == null) return;
        rememberQuality(active);
        Quality current = active.getQuality();
        if (active.isAutoQualityMode() || current == null || !target.getName().equals(current.getName())) {
            active.setAutoQualityMode(false);
            active.setQuality(target);
        }
    }

    private void rememberQuality(MediaPlayer active) {
        if (changedQuality) return;
        changedQuality = true;
        qualityWasAuto = active.isAutoQualityMode();
        Quality quality = active.getQuality();
        qualityBeforePolicy = quality == null ? null : quality.getName();
    }

    private void restoreQuality(MediaPlayer active) {
        if (!changedQuality) return;
        if (qualityWasAuto || qualityBeforePolicy == null) {
            active.setAutoQualityMode(true);
        } else {
            Quality original = named(active.getQualities(), qualityBeforePolicy);
            if (original == null) active.setAutoQualityMode(true);
            else active.setQuality(original);
        }
        clearQualityMemory();
    }

    private void clearQualityMemory() {
        changedQuality = false;
        qualityWasAuto = false;
        qualityBeforePolicy = null;
    }

    private static Quality lowestVideo(MediaPlayer player) {
        Quality best = null;
        Set<Quality> qualities = player.getQualities();
        if (qualities == null) return null;
        for (Quality quality : qualities) {
            if (quality == null || isAudioOnly(quality)) continue;
            if (best == null || quality.getBitrate() < best.getBitrate() ||
                    (quality.getBitrate() == best.getBitrate() && quality.getHeight() < best.getHeight())) best = quality;
        }
        return best;
    }

    private static Quality audioOnly(MediaPlayer player) {
        Set<Quality> qualities = player.getQualities();
        if (qualities == null) return null;
        for (Quality quality : qualities) if (quality != null && isAudioOnly(quality)) return quality;
        return null;
    }

    private static boolean isAudioOnly(Quality quality) {
        return "audio_only".equals(quality.getName()) || (quality.getWidth() == 0 && quality.getHeight() == 0);
    }

    private static Quality named(Set<Quality> qualities, String name) {
        if (qualities == null || name == null) return null;
        for (Quality quality : qualities) if (quality != null && name.equals(quality.getName())) return quality;
        return null;
    }

    private void persistUsage() {
        preferences.edit().putString("watched_day", watchedDay).putLong("watched_ms", watchedMillis).apply();
    }

    private void announce(ViewingPolicy.Stage stage) {
        String text;
        if (stage == ViewingPolicy.Stage.LOWEST_VIDEO) text = "30 minutes : qualité vidéo minimale";
        else if (stage == ViewingPolicy.Stage.AUDIO_ONLY) text = "35 minutes : audio uniquement";
        else if (stage == ViewingPolicy.Stage.STOPPED) text = "Twitch n’est pas disponible pour le moment";
        else return;
        main.post(() -> Toast.makeText(application, text, Toast.LENGTH_LONG).show());
    }
}
