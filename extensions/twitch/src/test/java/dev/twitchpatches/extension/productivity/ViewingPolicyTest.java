package dev.twitchpatches.extension.productivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.Test;

public class ViewingPolicyTest {
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final ZonedDateTime WEEKDAY = ZonedDateTime.of(2026, 12, 23, 14, 0, 0, 0, PARIS);
    private static final ZonedDateTime WEEKEND = ZonedDateTime.of(2026, 12, 26, 14, 0, 0, 0, PARIS);

    @Test
    public void weekdayComfortZoneHasFullColorAndNoDelay() {
        ViewingPolicy.Decision decision = ViewingPolicy.evaluate(WEEKDAY, 10 * ViewingPolicy.MINUTE_MS);
        assertEquals(ViewingPolicy.Stage.NORMAL, decision.stage);
        assertEquals(1.0f, decision.saturation, 0.001f);
        assertEquals(0, decision.interStreamDelaySeconds);
        assertFalse(decision.weekend);
    }

    @Test
    public void weekdayDesaturatesLinearlyFrom15To30MinutesWith5sDelay() {
        ViewingPolicy.Decision start = ViewingPolicy.evaluate(WEEKDAY, 15 * ViewingPolicy.MINUTE_MS);
        ViewingPolicy.Decision mid = ViewingPolicy.evaluate(WEEKDAY, 22 * ViewingPolicy.MINUTE_MS + 30_000L);
        assertEquals(ViewingPolicy.Stage.NORMAL, start.stage);
        assertEquals(1.0f, start.saturation, 0.001f);
        assertEquals(5, start.interStreamDelaySeconds);
        assertEquals(0.5f, mid.saturation, 0.001f);
        assertEquals(5, mid.interStreamDelaySeconds);
    }

    @Test
    public void weekdayEntersAudioOnlyAt30MinutesAndBlocksAt60Minutes() {
        ViewingPolicy.Decision at30 = ViewingPolicy.evaluate(WEEKDAY, 30 * ViewingPolicy.MINUTE_MS);
        ViewingPolicy.Decision at45 = ViewingPolicy.evaluate(WEEKDAY, 45 * ViewingPolicy.MINUTE_MS);
        ViewingPolicy.Decision at60 = ViewingPolicy.evaluate(WEEKDAY, 60 * ViewingPolicy.MINUTE_MS);

        assertEquals(ViewingPolicy.Stage.AUDIO_ONLY, at30.stage);
        assertEquals(0.0f, at30.saturation, 0.001f);
        assertEquals(15, at30.interStreamDelaySeconds);

        assertEquals(ViewingPolicy.Stage.AUDIO_ONLY, at45.stage);
        assertEquals(0.0f, at45.saturation, 0.001f);
        assertEquals(30, at45.interStreamDelaySeconds);

        assertEquals(ViewingPolicy.Stage.BLOCKED_DAILY_LIMIT, at60.stage);
        assertTrue(at60.stage.isBlocked());
        assertEquals(0.0f, at60.saturation, 0.001f);
    }

    @Test
    public void weekendCurvesMatch45To90DesaturationAudioAt90AndStopAt120() {
        ViewingPolicy.Decision at30 = ViewingPolicy.evaluate(WEEKEND, 30 * ViewingPolicy.MINUTE_MS);
        ViewingPolicy.Decision at45 = ViewingPolicy.evaluate(WEEKEND, 45 * ViewingPolicy.MINUTE_MS);
        ViewingPolicy.Decision at70 = ViewingPolicy.evaluate(WEEKEND, 70 * ViewingPolicy.MINUTE_MS);
        ViewingPolicy.Decision at80 = ViewingPolicy.evaluate(WEEKEND, 80 * ViewingPolicy.MINUTE_MS);
        ViewingPolicy.Decision at90 = ViewingPolicy.evaluate(WEEKEND, 90 * ViewingPolicy.MINUTE_MS);
        ViewingPolicy.Decision at120 = ViewingPolicy.evaluate(WEEKEND, 120 * ViewingPolicy.MINUTE_MS);

        assertTrue(at30.weekend);
        assertEquals(ViewingPolicy.Stage.NORMAL, at30.stage);
        assertEquals(1.0f, at30.saturation, 0.001f);
        assertEquals(0, at30.interStreamDelaySeconds);

        assertEquals(1.0f, at45.saturation, 0.001f);
        assertEquals(5, at45.interStreamDelaySeconds);

        assertEquals(0.45f, at70.saturation, 0.001f);
        assertEquals(15, at70.interStreamDelaySeconds);

        assertEquals(0.225f, at80.saturation, 0.001f);
        assertEquals(15, at80.interStreamDelaySeconds);

        assertEquals(ViewingPolicy.Stage.AUDIO_ONLY, at90.stage);
        assertEquals(0.0f, at90.saturation, 0.001f);
        assertEquals(30, at90.interStreamDelaySeconds);

        assertEquals(ViewingPolicy.Stage.BLOCKED_DAILY_LIMIT, at120.stage);
        assertTrue(at120.stage.isBlocked());
    }

    @Test
    public void overnightCutoffBlocksPlaybackBetween23And07() {
        ZonedDateTime late = ZonedDateTime.of(2026, 12, 26, 23, 0, 0, 0, PARIS);
        ZonedDateTime early = ZonedDateTime.of(2026, 12, 27, 6, 59, 0, 0, PARIS);
        ZonedDateTime morning = ZonedDateTime.of(2026, 12, 27, 7, 0, 0, 0, PARIS);

        assertEquals(ViewingPolicy.Stage.BLOCKED_OVERNIGHT, ViewingPolicy.evaluate(late, 0L).stage);
        assertEquals(ViewingPolicy.Stage.BLOCKED_OVERNIGHT, ViewingPolicy.evaluate(early, 0L).stage);
        assertEquals(ViewingPolicy.Stage.NORMAL, ViewingPolicy.evaluate(morning, 0L).stage);
    }
}
