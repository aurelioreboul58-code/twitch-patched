package com.amazonaws.ivs.player;

import java.util.Set;

/** Compile-only subset supplied by Twitch's bundled IVS player. */
public interface Player {
    Set<Quality> getQualities();
    Quality getQuality();
    boolean isAutoQualityMode();
    void pause();
    void play();
    void setAutoQualityMode(boolean enabled);
    void setQuality(Quality quality);
}
