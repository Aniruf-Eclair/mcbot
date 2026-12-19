package mcbot.attention.algorithm.spatial;

import static mcbot.attention.algorithm.spatial.domain.ForecastAvailability.STATUS_AVAILABLE;
import static mcbot.attention.algorithm.spatial.domain.ForecastAvailability.STATUS_UNAVAILABLE;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class MotionForecastAvailabilityTest {
    private final Object binding = new Object();
    private final SubjectKey sheep = new SubjectKey("overworld", UUID.randomUUID(), null);

    private ObservedFrame frame(long tick, double x, double eye) {
        return new ObservedFrame(binding, tick, tick + 100, Vec3d.of(eye, 0, 0),
                Map.of(sheep, new ObservedContact("sheep", Vec3d.of(x, 0, 0), false)));
    }

    @Test public void continuousHistoryYieldsFourTickForecastWithSourceAndExpiry() {
        var frames = List.of(frame(0, 6, 0), frame(4, 5.6, 0), frame(8, 5.2, 0));
        var availability = MotionForecast.availability(frames, sheep, "sheep", 108L, null, null, false);
        assertEquals(STATUS_AVAILABLE, availability.getStatus());
        assertEquals(List.of(0L, 4L, 8L), availability.getSourceClientTicks());
        assertEquals(Long.valueOf(100), availability.getSourceWorldTickFrom());
        assertEquals(Long.valueOf(108), availability.getSourceWorldTickTo());
        assertEquals(Long.valueOf(112), availability.getExpiryWorldTick());
        assertEquals(Integer.valueOf(4), availability.getHorizonTicks());
        assertNotNull(availability.getDisplacementWorld());
        assertEquals("continuous_history", availability.getConfidenceBasis());
        assertEquals("unverified", availability.getVerification());
    }

    @Test public void shortAndLongGapsUseDistinctReasons() {
        var a = frame(0, 6, 0);
        var b = frame(4, 5.6, 0);
        var c = frame(8, 5.2, 0);
        assertEquals("short_sample_gap", MotionForecast.availability(
                List.of(a, new ObservedFrame(binding, 2L, 102L, Vec3d.ZERO, b.getContacts()), c),
                sheep, "sheep", 108L, null, null, false).getReason());
        assertEquals("long_sample_gap", MotionForecast.availability(
                List.of(a, b, new ObservedFrame(binding, 16L, 116L, Vec3d.ZERO, c.getContacts())),
                sheep, "sheep", 116L, null, null, false).getReason());
    }

    @Test public void freezeAndSuddenTurnReportDistinctOutcomes() {
        var a = frame(0, 6, 0);
        var b = frame(4, 5.6, 0);
        var c = frame(8, 5.2, 0);
        assertEquals("frozen", MotionForecast.availability(
                List.of(frame(0, 5.6, 0), frame(4, 5.6, 0)), sheep, "sheep", 104L, null, null, false).getReason());
        assertEquals("stopped_no_extrapolation", MotionForecast.availability(
                List.of(a, b, frame(8, 5.6, 0)), sheep, "sheep", 108L, null, null, false).getReason());
        assertEquals("sudden_turn", MotionForecast.availability(
                List.of(a, b, frame(8, 6, 0)), sheep, "sheep", 108L, null, null, false).getReason());
    }

    @Test public void sameUuidNewBindingDoesNotContinueTrack() {
        var a = frame(0, 6, 0);
        var b = frame(4, 5.6, 0);
        var c = frame(8, 5.2, 0);
        var rebound = new ObservedFrame(new Object(), 4L, 104L, Vec3d.ZERO, b.getContacts());
        assertEquals("binding_generation_changed", MotionForecast.availability(
                List.of(a, rebound, c), sheep, "sheep", 108L, null, null, false).getReason());
    }

    @Test public void emptyHistoryIsUnavailable() {
        assertEquals(STATUS_UNAVAILABLE, MotionForecast.availability(List.of(), sheep, "sheep", 0L,
                null, null, false).getStatus());
    }

    @Test public void requestAfterHorizonIsExpiredRatherThanFresh() {
        var frames = List.of(sample(92, 6), sample(96, 5.6), sample(100, 5.2));
        assertEquals(STATUS_AVAILABLE, MotionForecast.availability(frames, sheep, "sheep", 100L,
                null, null, false).getStatus());
        var stale = MotionForecast.availability(frames, sheep, "sheep", 130L, null, null, false);
        assertEquals(STATUS_UNAVAILABLE, stale.getStatus());
        assertEquals("expired", stale.getReason());
        assertEquals("missing_request_clock", MotionForecast.availability(frames, sheep, "sheep", null,
                null, null, false).getReason());
    }

    private ObservedFrame sample(long worldTick, double x) {
        return new ObservedFrame(binding, worldTick, worldTick, Vec3d.ZERO,
                Map.of(sheep, new ObservedContact("sheep", Vec3d.of(x, 0, 0), false)));
    }
}