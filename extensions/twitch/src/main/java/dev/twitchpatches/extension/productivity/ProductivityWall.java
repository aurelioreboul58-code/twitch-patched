package dev.twitchpatches.extension.productivity;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.WeakHashMap;

/** Displays the non-dismissible Twitch gate while no viewing quota is available. */
final class ProductivityWall implements Application.ActivityLifecycleCallbacks {
    private static final WeakHashMap<Activity, FrameLayout> walls = new WeakHashMap<>();

    static void initialize(Application application) {
        application.registerActivityLifecycleCallbacks(new ProductivityWall());
    }

    static void refreshAll() {
        for (Activity activity : walls.keySet().toArray(new Activity[0])) refresh(activity);
    }

    private static void refresh(Activity activity) {
        if (activity == null || activity.isFinishing() || activity instanceof GateImportActivity) return;
        activity.getWindow().getDecorView().post(() -> {
            ViewGroup root = activity.findViewById(android.R.id.content);
            if (root == null) return;
            FrameLayout wall = walls.get(activity);
            if (wall == null || wall.getParent() != root) {
                wall = create(activity);
                walls.put(activity, wall);
                root.addView(wall, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            wall.setVisibility(ProductivityRuntime.shouldBlockApplication() ? View.VISIBLE : View.GONE);
        });
    }

    private static FrameLayout create(Activity activity) {
        FrameLayout overlay = new FrameLayout(activity);
        overlay.setClickable(true);
        overlay.setFocusable(true);
        overlay.setBackgroundColor(Color.rgb(20, 15, 25));
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(activity, 28), dp(activity, 28), dp(activity, 28), dp(activity, 28));

        TextView title = text(activity, "Temps de travail requis", 28, Color.WHITE);
        title.setGravity(Gravity.CENTER);
        content.addView(title, matchWidth());
        TextView explanation = text(activity,
                "Éteins ton téléphone, travaille, puis importe le fichier periodes_eteintes.txt généré aujourd’hui par aShell.",
                17, Color.rgb(225, 220, 230));
        explanation.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams explanationParams = matchWidth();
        explanationParams.topMargin = dp(activity, 18);
        content.addView(explanation, explanationParams);
        TextView rule = text(activity,
                "1 h éteinte = 15 min • 2 h = 30 min • 3 h = 1 h • 4 h = 1 h 30\n"
                        + "Les périodes avant 12 h en semaine, ou avant 8 h le week-end, ne comptent pas.",
                14, Color.rgb(180, 170, 190));
        rule.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ruleParams = matchWidth();
        ruleParams.topMargin = dp(activity, 22);
        content.addView(rule, ruleParams);
        Button importButton = new Button(activity);
        importButton.setAllCaps(false);
        importButton.setText("Importer periodes_eteintes.txt");
        importButton.setTextColor(Color.WHITE);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.rgb(100, 55, 170));
        background.setCornerRadius(dp(activity, 12));
        importButton.setBackground(background);
        importButton.setOnClickListener(view -> activity.startActivity(new Intent(activity, GateImportActivity.class)));
        LinearLayout.LayoutParams buttonParams = matchWidth();
        buttonParams.topMargin = dp(activity, 28);
        content.addView(importButton, buttonParams);
        overlay.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return overlay;
    }

    private static TextView text(Activity activity, String value, int sizeSp, int color) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(sizeSp);
        text.setTextColor(color);
        return text;
    }

    private static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    @Override public void onActivityResumed(Activity activity) {
        if (!(activity instanceof GateImportActivity)) {
            ProductivityRuntime.appVisibilityChanged(true);
            refresh(activity);
        }
    }

    @Override public void onActivityPaused(Activity activity) {
        if (!(activity instanceof GateImportActivity)) ProductivityRuntime.appVisibilityChanged(false);
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { walls.remove(activity); }
}
