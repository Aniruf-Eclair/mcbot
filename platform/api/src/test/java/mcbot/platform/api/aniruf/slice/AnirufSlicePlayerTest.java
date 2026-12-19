package mcbot.platform.api.aniruf.slice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class AnirufSlicePlayerTest {

    private static final AnirufRef SELF =
            new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));

    @Test
    public void forTicks_cellsContributeOnEachLocalTick_thenFinished() {
        AtomicInteger cellAContributions = new AtomicInteger();
        AtomicInteger cellBContributions = new AtomicInteger();
        List<Integer> ticksSeenA = new ArrayList<>();
        List<Integer> ticksSeenB = new ArrayList<>();

        AnirufSlicePlan plan = new AnirufSliceTimeline()
                .forTicks(0, 3, (self, sliceTick, sink) -> {
                    cellAContributions.incrementAndGet();
                    ticksSeenA.add(sliceTick);
                })
                .forTicks(0, 3, (self, sliceTick, sink) -> {
                    cellBContributions.incrementAndGet();
                    ticksSeenB.add(sliceTick);
                })
                .freeze();

        AnirufTickDriver driver = AnirufSlicePlayers.play(plan);
        assertFalse(driver.isFinished());

        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        for (int i = 0; i < 3; i++) {
            assertFalse(driver.isFinished());
            driver.tick(SELF, i, sink);
        }

        assertEquals(3, cellAContributions.get());
        assertEquals(3, cellBContributions.get());
        assertEquals(List.of(0, 1, 2), ticksSeenA);
        assertEquals(List.of(0, 1, 2), ticksSeenB);
        assertTrue(driver.isFinished());

        driver.tick(SELF, 99L, sink);
        assertEquals(3, cellAContributions.get());
    }
}