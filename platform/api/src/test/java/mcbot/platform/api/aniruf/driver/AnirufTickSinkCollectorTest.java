package mcbot.platform.api.aniruf.driver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import mcbot.common.domain.Coords;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufMeleePressActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufUseActivityParam;
import mcbot.platform.api.aniruf.control.AnirufControlOffers;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

/** One-tick collector: control offer/revoke, activities, release/cancel, read-only views. */
public class AnirufTickSinkCollectorTest {

    private static final BlockRef BLOCK = new BlockRef("minecraft:overworld", new Coords(1, 2, 3));
    private static final EntityRef TARGET =
            new EntityRef(java.util.UUID.randomUUID(), "minecraft:overworld");

    @Test
    public void singleTick_collectsControlActivitiesReleaseAndCancel_withFilteredControlView() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();

        AnirufLocomotionParam walk = new AnirufLocomotionParam();
        walk.setForward(1.0);
        sink.control().offer(AnirufControlOffers.of("alpha", 1, walk));

        AnirufLocomotionParam sprint = new AnirufLocomotionParam();
        sprint.setForward(0.5);
        sprint.setSprint(true);
        sink.control().offer(AnirufControlOffers.of("beta", 2, sprint));
        sink.control().revoke("alpha");

        AnirufDigActivityParam digA = new AnirufDigActivityParam();
        digA.setRequestId(10L);
        digA.setBlock(BLOCK);
        AnirufDigActivityParam digB = new AnirufDigActivityParam();
        digB.setRequestId(11L);
        digB.setBlock(BLOCK);
        sink.activity().dig(digA);
        sink.activity().dig(digB);

        AnirufMeleePressActivityParam melee = new AnirufMeleePressActivityParam();
        melee.setRequestId(20L);
        melee.setTarget(TARGET);
        sink.activity().meleePress(melee);

        AnirufUseActivityParam use = new AnirufUseActivityParam();
        use.setRequestId(30L);
        use.setUse(new AnirufUseParam());
        sink.activity().use(use);

        sink.activity().release(10L);
        sink.activity().cancel(11L);

        List<String> liveSources =
                sink.controlOffers().stream().map(o -> o.getSourceId()).toList();
        assertEquals(List.of("beta"), liveSources);
        assertEquals(2, sink.digs().size());
        assertEquals(10L, sink.digs().get(0).getRequestId());
        assertEquals(1, sink.meleePresses().size());
        assertEquals(1, sink.uses().size());
        assertEquals(List.of(10L), sink.releases());
        assertEquals(List.of(11L), sink.cancels());

        sink.control().offer(AnirufControlOffers.of("alpha", 3, walk));
        assertEquals(List.of("beta", "alpha"), sink.controlOffers().stream()
                .map(o -> o.getSourceId())
                .toList());
    }

    @Test
    public void controlOffersView_isImmutableSnapshot() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        sink.control().offer(AnirufControlOffers.of("only", 1, new AnirufLocomotionParam()));
        List<?> first = sink.digs();
        sink.activity().dig(new AnirufDigActivityParam());
        assertTrue(first.isEmpty());
        assertEquals(1, sink.digs().size());
    }
}