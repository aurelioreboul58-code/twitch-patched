package dev.twitchpatches.extension.productivity;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;

/** Applies gradual desaturation, non-blocking stream delay countdowns, and fallback audio-only cover. */
final class ProductivityUi implements Application.ActivityLifecycleCallbacks {
    private static WeakReference<Activity> current = new WeakReference<>(null);
    private static volatile int saturationPercent = 100;
    private static volatile int delayRemainingSeconds;
    private static volatile boolean fallbackAudioVeil;
    private static int appliedSaturation = -1;
    private static WeakReference<View> appliedDecor = new WeakReference<>(null);
    private static WeakReference<FrameLayout> delayOverlay = new WeakReference<>(null);
    private static WeakReference<TextView> delayLabel = new WeakReference<>(null);
    private static WeakReference<FrameLayout> audioVeil = new WeakReference<>(null);

    static void initialize(Application application) {
        application.registerActivityLifecycleCallbacks(new ProductivityUi());
    }

    static void update(float saturation, int delaySeconds, boolean showAudioVeil) {
        saturationPercent = Math.max(0, Math.min(100, Math.round(saturation * 100f)));
        delayRemainingSeconds = Math.max(0, delaySeconds);
        fallbackAudioVeil = showAudioVeil;
        refreshCurrent();
    }

    static void refreshCurrent() {
        Activity activity = current.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> applyTo(activity));
    }

    private static void applyTo(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        applyDesaturation(activity);
        applyDelayOverlay(activity);
        applyAudioVeil(activity);
    }

    private static void applyDesaturation(Activity activity) {
        View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
        if (decor == null) return;
        int target = ProductivityRuntime.enabled() ? saturationPercent : 100;
        if (appliedDecor.get() == decor && appliedSaturation == target) return;
        appliedDecor = new WeakReference<>(decor);
        appliedSaturation = target;
        if (target >= 100) {
            decor.setLayerType(View.LAYER_TYPE_NONE, null);
            return;
        }
        ColorMatrix matrix = new ColorMatrix();
        matrix.setSaturation(target / 100f);
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(matrix));
        decor.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }

    private static void applyDelayOverlay(Activity activity) {
        ViewGroup root = activity.findViewById(android.R.id.content);
        if (root == null) return;
        int remaining = ProductivityRuntime.enabled() ? delayRemainingSeconds : 0;
        FrameLayout overlay = delayOverlay.get();
        if (remaining <= 0) {
            if (overlay != null) overlay.setVisibility(View.GONE);
            return;
        }
        if (overlay == null || overlay.getParent() != root) {
            overlay = createDelayOverlay(activity);
            delayOverlay = new WeakReference<>(overlay);
            root.addView(overlay, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        TextView label = delayLabel.get();
        if (label != null) label.setText("Ouverture du stream dans " + remaining + " s");
        overlay.setVisibility(View.VISIBLE);
    }

    private static FrameLayout createDelayOverlay(Activity activity) {
        FrameLayout backdrop = new FrameLayout(activity);
        backdrop.setBackgroundColor(Color.argb(215, 18, 18, 22));
        backdrop.setClickable(true);
        backdrop.setFocusable(true);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(activity, 24);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.rgb(32, 32, 38));
        cardBg.setCornerRadius(dp(activity, 16));
        card.setBackground(cardBg);

        TextView countdown = new TextView(activity);
        countdown.setTextColor(Color.WHITE);
        countdown.setTextSize(20);
        countdown.setGravity(Gravity.CENTER);
        delayLabel = new WeakReference<>(countdown);
        card.addView(countdown);

        TextView hint = new TextView(activity);
        hint.setText("Prends une seconde avant de lancer ce stream.");
        hint.setTextColor(Color.rgb(190, 190, 200));
        hint.setTextSize(14);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(activity, 10);
        card.addView(hint, hintParams);

        Button cancel = new Button(activity);
        cancel.setAllCaps(false);
        cancel.setText("Annuler et naviguer");
        cancel.setTextColor(Color.WHITE);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.rgb(80, 80, 92));
        btnBg.setCornerRadius(dp(activity, 10));
        cancel.setBackground(btnBg);
        cancel.setOnClickListener(view -> ProductivityRuntime.cancelDelay());
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnParams.topMargin = dp(activity, 18);
        card.addView(cancel, btnParams);

        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        int margin = dp(activity, 24);
        cardParams.setMargins(margin, margin, margin, margin);
        backdrop.addView(card, cardParams);
        return backdrop;
    }

    private static void applyAudioVeil(Activity activity) {
        FrameLayout veil = audioVeil.get();
        boolean show = ProductivityRuntime.enabled() && fallbackAudioVeil;
        if (!show) {
            if (veil != null && veil.getParent() instanceof ViewGroup parent) parent.removeView(veil);
            audioVeil.clear();
            return;
        }
        ViewGroup root = activity.findViewById(android.R.id.content);
        View surface = root == null ? null : findLargestSurface(root, null);
        if (surface == null || !(surface.getParent() instanceof ViewGroup parent)) return;
        if (veil == null || veil.getParent() != parent) {
            if (veil != null && veil.getParent() instanceof ViewGroup old) old.removeView(veil);
            veil = createAudioVeil(activity);
            audioVeil = new WeakReference<>(veil);
            int index = Math.min(parent.getChildCount(), parent.indexOfChild(surface) + 1);
            parent.addView(veil, index, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        veil.setVisibility(View.VISIBLE);
    }

    private static FrameLayout createAudioVeil(Activity activity) {
        FrameLayout veil = new FrameLayout(activity);
        veil.setBackgroundColor(Color.rgb(16, 16, 18));
        veil.setClickable(false);
        veil.setFocusable(false);
        TextView text = new TextView(activity);
        text.setText("Mode Audio uniquement");
        text.setTextColor(Color.rgb(210, 210, 215));
        text.setTextSize(16);
        text.setGravity(Gravity.CENTER);
        veil.addView(text, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return veil;
    }

    private static View findLargestSurface(View view, View best) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return best;
        if (view instanceof SurfaceView || view instanceof TextureView) {
            long area = (long) view.getWidth() * view.getHeight();
            if (area > 0 && (best == null || area > (long) best.getWidth() * best.getHeight())) best = view;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0, count = group.getChildCount(); i < count; i++) {
                best = findLargestSurface(group.getChildAt(i), best);
            }
        }
        return best;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    @Override public void onActivityResumed(Activity activity) {
        current = new WeakReference<>(activity);
        ProductivityRuntime.appVisibilityChanged(true);
        applyTo(activity);
    }

    @Override public void onActivityPaused(Activity activity) {
        if (current.get() == activity) ProductivityRuntime.appVisibilityChanged(false);
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) {
        if (current.get() == activity) {
            current.clear();
            delayOverlay.clear();
            delayLabel.clear();
            audioVeil.clear();
        }
    }
}
