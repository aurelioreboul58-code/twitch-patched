package dev.twitchpatches.extension.productivity;

import dev.twitchpatches.extension.settings.SettingSection;
import dev.twitchpatches.extension.settings.ToggleSetting;

final class ProductivitySetting implements ToggleSetting {
    @Override public String key() { return "twitch_productivity_limit"; }
    @Override public String title() { return "Activate permanent Twitch limit"; }
    @Override public String summary() {
        return "Weekends only. 30 min low video, 35 min audio only, 40 min stop. Cannot be disabled without reinstalling Twitch.";
    }
    @Override public SettingSection section() { return SettingSection.PLAYBACK; }
    @Override public boolean isEnabled() { return ProductivityRuntime.enabled(); }
    @Override public void setEnabled(boolean value) {
        if (value) ProductivityRuntime.activate();
    }
}
