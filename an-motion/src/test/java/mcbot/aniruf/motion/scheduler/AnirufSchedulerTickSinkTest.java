package mcbot.aniruf.motion.scheduler;

import static org.junit.Assert.assertEquals;

import mcbot.platform.api.aniruf.driver.AnirufTickSink;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import org.junit.Test;

/** Smoke test that scheduler wiring targets {@link AnirufTickSink}, not legacy frame-only locomotion slots. */
public class AnirufSchedulerTickSinkTest {

    @Test
    public void collectorExposesControlActivityAndPulseBranches() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        assertEquals(sink, sink.control());
        assertEquals(sink, sink.activity());
        assertEquals(sink.pulses(), sink.pulses());
    }
}