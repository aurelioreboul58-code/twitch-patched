package dev.twitchpatches.extension.productivity;

import dev.twitchpatches.extension.settings.SettingSection;
import dev.twitchpatches.extension.settings.ToggleSetting;

final class ProductivitySetting implements ToggleSetting {
    @Override public String key() { return "twitch_productivity_limit"; }
    @Override public String title() { return "Activate permanent Twitch productivity guard"; }
    @Override public String summary() {
        return "Gradually desaturates and adds stream delays, switches to audio-only at 30m weekdays / 90m weekends, and stops playback at 60m / 120m and 23:00-07:00 while keeping browsing available. Cannot be disabled without reinstalling Twitch.";
    }
    @Override public SettingSection section() { return SettingSection.PLAYBACK; }
    @Override public boolean isEnabled() { return ProductivityRuntime.enabled(); }
    @Override public void setEnabled(boolean value) {
        if (value) ProductivityRuntime.activate();
    }
}
