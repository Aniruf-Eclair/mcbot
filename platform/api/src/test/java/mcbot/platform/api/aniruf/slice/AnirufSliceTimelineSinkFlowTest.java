package mcbot.platform.api.aniruf.slice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import mcbot.common.domain.Coords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.control.AnirufControlOffers;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

/** Slice timeline writes sink: walk cells then dig at boundary tick. */
public class AnirufSliceTimelineSinkFlowTest {

    private static final AnirufRef SELF =
            new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
    private static final BlockRef BLOCK = new BlockRef("minecraft:overworld", new Coords(4, 5, 6));

    @Test
    public void walkCellsThenDigAtTick60_collectorMatchesSampledTicks() {
        AnirufLocomotionParam walk = new AnirufLocomotionParam();
        walk.setForward(1.0);

        AnirufSlicePlan plan = new AnirufSliceTimeline()
                .forTicks(0, 60, (self, sliceTick, sink) -> sink.control()
                        .offer(AnirufControlOffers.of("slice-walk", 1, walk)))
                .at(60, (self, sliceTick, sink) -> {
                    AnirufDigActivityParam dig = new AnirufDigActivityParam();
                    dig.setRequestId(sliceTick);
                    dig.setBlock(BLOCK);
                    sink.activity().dig(dig);
                })
                .freeze();

        AnirufTickDriver driver = AnirufSlicePlayers.play(plan);
        AnirufTickSinkCollector sinkTick0 = null;
        AnirufTickSinkCollector sinkTick59 = null;
        AnirufTickSinkCollector sinkTick60 = null;

        for (int local = 0; local <= 60; local++) {
            AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
            assertFalse(driver.isFinished());
            driver.tick(SELF, local, sink);
            if (local == 0) {
                sinkTick0 = sink;
            } else if (local == 59) {
                sinkTick59 = sink;
            } else if (local == 60) {
                sinkTick60 = sink;
            }
        }

        assertEquals(1.0, AnirufControlResolver.resolve(0L, sinkTick0.controlOffers()).forward(), 0.0);
        assertEquals(0, sinkTick0.digs().size());

        assertEquals(1.0, AnirufControlResolver.resolve(59L, sinkTick59.controlOffers()).forward(), 0.0);
        assertEquals(0, sinkTick59.digs().size());

        assertTrue(AnirufControlResolver.resolve(60L, sinkTick60.controlOffers()).neutral());
        assertEquals(1, sinkTick60.digs().size());
        assertEquals(60L, sinkTick60.digs().get(0).getRequestId());

        assertTrue(driver.isFinished());
        driver.tick(SELF, 99L, AnirufTickSinkCollector.create());
        assertTrue(driver.isFinished());
    }
}