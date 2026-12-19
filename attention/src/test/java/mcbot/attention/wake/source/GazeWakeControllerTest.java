package mcbot.attention.wake.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import mcbot.attention.exception.AttentionException;
import mcbot.attention.wake.WakeSourceRegistry;
import mcbot.attention.wake.domain.WakeSignal;
import mcbot.attention.wake.enums.WakePriority;
import org.junit.Test;

public class GazeWakeControllerTest {
    @Test
    public void registryFindsGazeOnsetMetadata() {
        WakeSourceRegistry registry = WakeSourceRegistry.scan(GazeWakeController.class);
        assertTrue(registry.contains(GazeWakeController.SOURCE_ID));
        var metadata = registry.metadata(GazeWakeController.SOURCE_ID).orElseThrow();
        assertEquals("attention.gaze.onset", metadata.getSourceId());
        assertEquals(WakePriority.NORMAL, metadata.getPriority());
        assertEquals(20, metadata.getCooldownTicks());
        assertEquals(40, metadata.getTtlTicks());
    }

    @Test
    public void gazeOnsetEmitsOneDetachedSignalWithExpectedFields() {
        var signals = new ArrayList<WakeSignal>();
        var controller = new GazeWakeController(signals::add);
        controller.gazeOnset(123L, "minecraft:overworld", "subject-1", "event-1", "visual_onset", 140L,
                "source=CENTER;sector=SOUTH");

        assertEquals(1, signals.size());
        var signal = signals.get(0);
        assertEquals(GazeWakeController.SOURCE_ID, signal.getSourceId());
        assertEquals(123L, signal.getServerTick());
        assertEquals(0L, signal.getBindingGeneration());
        assertEquals("minecraft:overworld", signal.getDimensionKey());
        assertEquals("subject-1", signal.getSubject());
        assertNull(signal.getTaskId());
        assertEquals("event-1", signal.getEventId());
        assertEquals("visual_onset", signal.getReason());
        assertEquals(140L, signal.getExpiresTick());
        assertEquals(WakePriority.NORMAL, signal.getPriority());
        assertEquals("source=CENTER;sector=SOUTH", signal.getEvidence());
    }

    @Test
    public void rejectsNullSink() {
        AttentionException failure = assertThrows(AttentionException.class, () -> new GazeWakeController(null));
        assertEquals("attention.wake.invalid_sink", failure.getCode());
    }
}
