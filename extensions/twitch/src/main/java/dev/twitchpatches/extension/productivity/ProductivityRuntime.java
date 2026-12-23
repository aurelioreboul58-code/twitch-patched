package dev.twitchpatches.extension.productivity;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;
import com.amazonaws.ivs.player.MediaPlayer;
import dev.twitchpatches.extension.settings.PatchSettings;
import java.lang.ref.WeakReference;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Permanent Twitch productivity guard with gradual desaturation, delays, audio-only and browse-only cutoff. */
public final class ProductivityRuntime {
    private static final long TICK_MS = 1_000L;
    private static final long MAX_TICK_ELAPSED_MS = 2_000L;
    private static final long TOAST_COOLDOWN_MS = 10_000L;
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static volatile ProductivityRuntime instance;

    private final Application application;
    private final DailyWatchStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WeakReference<MediaPlayer> player = new WeakReference<>(null);
    private boolean enabled;
    private boolean playing;
    private boolean appVisible;
    private long lastElapsed;
    private String approvedChannel = "";
    private String pendingChannel = "";
    private long delayUntilElapsedMs;
    private long lastBlockToastElapsedMs;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            synchronized (ProductivityRuntime.this) {
                if (!enabled || (!playing && delayUntilElapsedMs == 0L)) return;
                long now = SystemClock.elapsedRealtime();
                updateElapsed(now);
                apply(now);
                if (enabled && (playing || delayUntilElapsedMs > 0L)) main.postDelayed(this, TICK_MS);
            }
        }
    };

    private ProductivityRuntime(Application application) {
        this.application = application;
        store = new DailyWatchStore(application.getSharedPreferences("twitch_patches_productivity", 0));
        enabled = store.isEnabled();
        store.syncDay(ZonedDateTime.now(PARIS));
    }

    public static synchronized void initialize(Application application) {
        if (instance != null) return;
        instance = new ProductivityRuntime(application);
        PatchSettings.register(new ProductivitySetting());
        ProductivityUi.initialize(application);
    }

    public static void configure(MediaPlayer player, Object channel) {
        ProductivityRuntime runtime = instance;
        if (runtime != null) runtime.onConfigure(player, channel);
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
            runtime.store.lockEnabled();
            runtime.apply(SystemClock.elapsedRealtime());
        }
    }

    static void appVisibilityChanged(boolean visible) {
        ProductivityRuntime runtime = instance;
        if (runtime == null) return;
        synchronized (runtime) {
            runtime.appVisible = visible;
            runtime.lastElapsed = 0L;
            if (visible && runtime.enabled) runtime.apply(SystemClock.elapsedRealtime());
        }
    }

    static void cancelDelay() {
        ProductivityRuntime runtime = instance;
        if (runtime == null) return;
        synchronized (runtime) {
            runtime.delayUntilElapsedMs = 0L;
            runtime.pendingChannel = "";
            AudioOnlyEnforcer.safePause(runtime.player.get());
            runtime.playing = false;
            runtime.main.removeCallbacks(runtime.ticker);
            ViewingPolicy.Decision decision = ViewingPolicy.evaluate(ZonedDateTime.now(PARIS), runtime.store.watchedMillis());
            ProductivityUi.update(decision.saturation, 0, false);
        }
    }

    private synchronized void onConfigure(MediaPlayer next, Object channel) {
        if (next == null) return;
        player = new WeakReference<>(next);
        if (!enabled) return;
        long now = SystemClock.elapsedRealtime();
        ZonedDateTime parisNow = ZonedDateTime.now(PARIS);
        syncDayState(parisNow);
        String channelKey = channel == null ? ("player@" + System.identityHashCode(next)) : channel.toString();
        ViewingPolicy.Decision decision = ViewingPolicy.evaluate(parisNow, store.watchedMillis());
        if (decision.stage.isBlocked()) {
            delayUntilElapsedMs = 0L;
            pendingChannel = "";
            apply(now);
            return;
        }
        if (decision.interStreamDelaySeconds > 0 && !channelKey.equals(approvedChannel)) {
            int remainingSeconds;
            if (channelKey.equals(pendingChannel) && delayUntilElapsedMs > now) {
                remainingSeconds = (int) Math.ceil((delayUntilElapsedMs - now) / 1_000.0);
            } else {
                pendingChannel = channelKey;
                remainingSeconds = decision.interStreamDelaySeconds;
                delayUntilElapsedMs = now + remainingSeconds * 1_000L;
            }
            AudioOnlyEnforcer.safePause(next);
            playing = false;
            ProductivityUi.update(decision.saturation, remainingSeconds, false);
            scheduleTick();
        } else {
            approvedChannel = channelKey;
            delayUntilElapsedMs = 0L;
            pendingChannel = "";
            apply(now);
        }
    }

    private synchronized void observe(MediaPlayer next, boolean isPlaying) {
        if (!enabled || next == null) return;
        long now = SystemClock.elapsedRealtime();
        updateElapsed(now);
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
        delayUntilElapsedMs = 0L;
        pendingChannel = "";
        main.removeCallbacks(ticker);
        ViewingPolicy.Decision decision = ViewingPolicy.evaluate(ZonedDateTime.now(PARIS), store.watchedMillis());
        ProductivityUi.update(decision.saturation, 0, false);
    }

    private void updateElapsed(long now) {
        syncDayState(ZonedDateTime.now(PARIS));
        if (playing && appVisible && delayUntilElapsedMs == 0L && lastElapsed > 0L && now > lastElapsed) {
            store.addWatched(Math.min(MAX_TICK_ELAPSED_MS, now - lastElapsed));
        }
        lastElapsed = now;
    }

    private void apply(long now) {
        ZonedDateTime parisNow = ZonedDateTime.now(PARIS);
        syncDayState(parisNow);
        ViewingPolicy.Decision decision = ViewingPolicy.evaluate(parisNow, store.watchedMillis());
        MediaPlayer active = player.get();
        if (decision.stage.isBlocked()) {
            delayUntilElapsedMs = 0L;
            pendingChannel = "";
            AudioOnlyEnforcer.safePause(active);
            playing = false;
            main.removeCallbacks(ticker);
            ProductivityUi.update(decision.saturation, 0, false);
            announceBlock(decision.stage, now);
            return;
        }
        if (delayUntilElapsedMs > 0L) {
            long remainingMs = delayUntilElapsedMs - now;
            if (remainingMs > 0L) {
                AudioOnlyEnforcer.safePause(active);
                playing = false;
                ProductivityUi.update(decision.saturation, (int) Math.ceil(remainingMs / 1_000.0), false);
                return;
            }
            approvedChannel = pendingChannel;
            pendingChannel = "";
            delayUntilElapsedMs = 0L;
            AudioOnlyEnforcer.safePlay(active);
        }
        boolean fallbackVeil = false;
        if (decision.stage == ViewingPolicy.Stage.AUDIO_ONLY) {
            boolean appliedNative = AudioOnlyEnforcer.enforce(active);
            fallbackVeil = active != null && playing && !appliedNative;
            if (playing && store.markAudioOnlyAnnounced()) showToast("Mode audio uniquement actif sur Twitch");
        }
        ProductivityUi.update(decision.saturation, 0, fallbackVeil);
    }

    private void syncDayState(ZonedDateTime parisNow) {
        if (store.syncDay(parisNow)) {
            approvedChannel = "";
            pendingChannel = "";
            delayUntilElapsedMs = 0L;
        }
    }

    private void announceBlock(ViewingPolicy.Stage stage, long now) {
        if (now - lastBlockToastElapsedMs < TOAST_COOLDOWN_MS) return;
        lastBlockToastElapsedMs = now;
        showToast(stage == ViewingPolicy.Stage.BLOCKED_OVERNIGHT
                ? "Pause nocturne Twitch (23h-7h) : lecture desactivee, navigation libre"
                : "Limite quotidienne Twitch atteinte : lecture desactivee, navigation libre");
    }

    private void showToast(String message) {
        main.post(() -> Toast.makeText(application, message, Toast.LENGTH_LONG).show());
    }

    private void scheduleTick() {
        main.removeCallbacks(ticker);
        if (enabled && (playing || delayUntilElapsedMs > 0L)) main.postDelayed(ticker, TICK_MS);
    }
}
