package mcbot.forge.aniruf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import mcbot.attention.wake.WakeRuntime;
import mcbot.attention.wake.WakeSourceRegistry;
import mcbot.attention.wake.enums.WakeDecision;
import mcbot.attention.wake.source.GazeWakeController;
import org.junit.Test;

public class ForgeGazeWakeWiringTest {
    @Test
    public void forgeRegistryAcceptsGazeOnsetSignalIntoWakeRuntime() {
        WakeSourceRegistry registry = WakeSourceRegistry.scan(GazeWakeController.class);
        assertTrue(registry.contains(GazeWakeController.SOURCE_ID));

        try (var runtime = new WakeRuntime(registry)) {
            runtime.setScope("minecraft:overworld", 1L);
            var controller = new GazeWakeController(runtime);
            controller.gazeOnset(10L, "minecraft:overworld", "subject-1", "event-1", "visual_onset", 50L,
                    "source=CENTER;sector=SOUTH");

            var proposals = runtime.tick(10L);
            assertEquals(1, proposals.size());
            assertEquals(GazeWakeController.SOURCE_ID, proposals.get(0).getSourceId());
            assertEquals(1, runtime.count(WakeDecision.ACCEPTED));
            assertEquals(0, runtime.count(WakeDecision.REJECTED_UNKNOWN_SOURCE));
        }
    }
}
