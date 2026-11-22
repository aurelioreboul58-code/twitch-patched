package dev.twitchpatches.extension.productivity;

import java.time.LocalDateTime;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ViewingPolicyTest {
    @Test public void weekdaysAreAlwaysUnavailable() {
        assertEquals(ViewingPolicy.Stage.STOPPED, ViewingPolicy.stage(
                LocalDateTime.of(2026, 11, 23, 12, 0), 0));
    }

    @Test public void weekendsOpenOnlyFromSixUntilTwentyThree() {
        assertEquals(ViewingPolicy.Stage.STOPPED, ViewingPolicy.stage(
                LocalDateTime.of(2026, 11, 21, 5, 59), 0));
        assertEquals(ViewingPolicy.Stage.ALLOWED, ViewingPolicy.stage(
                LocalDateTime.of(2026, 11, 21, 6, 0), 0));
        assertEquals(ViewingPolicy.Stage.STOPPED, ViewingPolicy.stage(
                LocalDateTime.of(2026, 11, 22, 23, 0), 0));
    }

    @Test public void appliesTheDailyThirtyThirtyFiveFortyMinuteStages() {
        LocalDateTime saturday = LocalDateTime.of(2026, 11, 21, 12, 0);
        assertEquals(ViewingPolicy.Stage.ALLOWED, ViewingPolicy.stage(saturday, ViewingPolicy.LOWEST_VIDEO_MS - 1));
        assertEquals(ViewingPolicy.Stage.LOWEST_VIDEO, ViewingPolicy.stage(saturday, ViewingPolicy.LOWEST_VIDEO_MS));
        assertEquals(ViewingPolicy.Stage.AUDIO_ONLY, ViewingPolicy.stage(saturday, ViewingPolicy.AUDIO_ONLY_MS));
        assertEquals(ViewingPolicy.Stage.STOPPED, ViewingPolicy.stage(saturday, ViewingPolicy.STOP_MS));
    }
}
