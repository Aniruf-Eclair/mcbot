package mcbot.attention.algorithm.spatial;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.attention.algorithm.spatial.domain.MotionTrend;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.attention.visual.VisualCoverage;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class MotionForecastTest {
    private final Object binding = new Object();
    private final SubjectKey sheep = new SubjectKey("overworld", UUID.randomUUID(), null);

    private ObservedFrame frame(long tick, double x, double eye) {
        return new ObservedFrame(binding, tick, tick + 100, Vec3d.of(eye, 0, 0),
                Map.of(sheep, new ObservedContact("sheep", Vec3d.of(x, 0, 0), false)));
    }

    private MotionTrend estimate(List<ObservedFrame> frames, double x, double velocity) {
        return MotionForecast.estimate(frames, sheep, "sheep", 108, Vec3d.of(x, 0, 0),
                Vec3d.of(velocity, 0, 0), false);
    }

    @Test public void onlyTargetMotionContributesAndContinuousApproachIsReportedOnce() {
        var samples = List.of(frame(0, 6, 0), frame(4, 5.6, 0), frame(8, 5.2, 0));
        var trend = estimate(samples, 5.2, -.1);
        assertEquals("连续靠近", trend.getChange());
        assertEquals(-.4, trend.getDisplacement().x(), 1e-6);
        var coverage = new VisualCoverage();
        assertTrue(coverage.newChange(sheep, trend.getWorldTick()));
        assertFalse(coverage.newChange(sheep, trend.getWorldTick()));
        var longer = List.of(frame(0, 6.4, 0), frame(4, 6, 0), frame(8, 5.6, 0), frame(12, 5.2, 0));
        assertNull(MotionForecast.estimate(longer, sheep, "sheep", 112, Vec3d.of(5.2, 0, 0),
                Vec3d.of(-.1, 0, 0), false).getChange());
        assertNull(estimate(List.of(frame(0, 5, 0), frame(4, 5, .5), frame(8, 5, 1)), 5, 0));
        var together = estimate(List.of(frame(0, 5, 0), frame(4, 5.4, .4), frame(8, 5.8, .8)), 5.8, .1);
        assertNull(together.getChange());
        assertEquals(.4, together.getDisplacement().x(), 1e-6);
    }

    @Test public void stopAndReverseAreFactsOnlyAndNewClientMotionVetoesOldTrend() {
        var a = frame(0, 6, 0);
        var b = frame(4, 5.6, 0);
        var stop = estimate(List.of(a, b, frame(8, 5.6, 0)), 5.6, 0);
        assertEquals("停下", stop.getChange());
        assertNull(stop.getDisplacement());
        var turn = estimate(List.of(a, b, frame(8, 6, 0)), 6, .1);
        assertEquals("转向", turn.getChange());
        assertNull(turn.getDisplacement());
        var steady = List.of(a, b, frame(8, 5.2, 0));
        assertNull(estimate(steady, 5.2, 0));
        assertNull(estimate(steady, 5.2, .1));
        assertNull(estimate(steady, 9, -.1));
        assertNull(estimate(List.of(a, b, frame(8, 12, 0)), 12, 1.6));
    }

    @Test public void gapsLossClockMismatchAndBindingChangesDoNotPredict() {
        var a = frame(0, 6, 0);
        var b = frame(4, 5.6, 0);
        var c = frame(8, 5.2, 0);
        assertNull(estimate(List.of(b, c), 5.2, -.1));
        assertNull(estimate(List.of(a, new ObservedFrame(binding, 4L, 104L, Vec3d.ZERO, Map.of()), c), 5.2, -.1));
        assertNull(estimate(List.of(a, new ObservedFrame(new Object(), 4L, 104L, Vec3d.ZERO, b.getContacts()), c), 5.2, -.1));
        assertNull(estimate(List.of(a, new ObservedFrame(binding, 4L, 105L, Vec3d.ZERO, b.getContacts()), c), 5.2, -.1));
        assertNull(MotionForecast.estimate(List.of(a, b, c), sheep, "sheep", 113, Vec3d.of(4.7, 0, 0),
                Vec3d.of(-.1, 0, 0), false));
        assertNull(MotionForecast.estimate(List.of(a, b, c), sheep, "wolf", 108, Vec3d.of(5.2, 0, 0),
                Vec3d.of(-.1, 0, 0), false));
    }

    @Test public void twoPositiveHitsCanReportNewThreatButNotPredict() {
        var b = new ObservedFrame(binding, 8L, 108L, Vec3d.ZERO,
                Map.of(sheep, new ObservedContact("sheep", Vec3d.of(5, 0, 0), true)));
        var result = MotionForecast.estimate(List.of(frame(4, 5, 0), b), sheep, "sheep", 108,
                Vec3d.of(5, 0, 0), Vec3d.ZERO, true);
        assertEquals("新威胁", result.getChange());
        assertNull(result.getDisplacement());
    }
}
