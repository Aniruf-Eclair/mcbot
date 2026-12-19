package mcbot.aniruf.hook.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.status.StatusQuery;
import mcbot.aniruf.status.domain.StatusParam;
import mcbot.aniruf.status.domain.StatusResult;
import mcbot.aniruf.hook.breath.constant.LowAirHookIds;
import mcbot.aniruf.hook.runtime.domain.HookSignalResult;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import java.util.List;
import org.junit.Test;

public class HookRuntimeTest {
    private static final String DIMENSION = "minecraft:overworld";
    private static final int MAX_AIR = 300;

    private static final EntityDetailRead NO_DETAILS = new EntityDetailRead() {
        @Override
        public EntityGeometryView geometry(EntityRef entity) {
            throw new AssertionError();
        }

        @Override
        public Optional<List<EntityEffectView>> effects(EntityRef entity) {
            return Optional.empty();
        }

        @Override
        public Optional<EntityEquipmentView> equipment(EntityRef entity) {
            return Optional.empty();
        }

        @Override
        public Optional<AnirufItemStackView> droppedItem(EntityRef entity) {
            return Optional.empty();
        }
    };

    private static final class StubSession implements AnirufSession {
        private AnirufRef body;

        @Override
        public Optional<AnirufRef> bound() {
            return Optional.ofNullable(body);
        }

        @Override
        public void bind(EntityRef entity) {
            body = new AnirufRef(entity);
        }

        void setBinding(AnirufRef ref) {
            body = ref;
        }

        @Override
        public void clear() {
            body = null;
        }

        @Override
        public void tick() {
            throw new AssertionError();
        }

        @Override
        public void setTickDriver(AnirufTickDriver driver) {
            throw new AssertionError();
        }

        @Override
        public AnirufTickDriver tickDriver() {
            return AnirufTickDrivers.noOp();
        }
    }

    private final UUID playerId = UUID.randomUUID();
    private final AtomicInteger statusReads = new AtomicInteger();
    private final AtomicReference<Integer> airSupply = new AtomicReference<>(MAX_AIR);
    private final AtomicReference<Integer> maxAirSupply = new AtomicReference<>(MAX_AIR);

    private AnirufRef ref(String dimension) {
        return new AnirufRef(new EntityRef(playerId, dimension));
    }

    private StatusQuery countingStatus() {
        AnirufStatusRead status = self -> {
            statusReads.incrementAndGet();
            var result = new AnirufStatusResult();
            result.setAirSupply(airSupply.get());
            result.setMaxAirSupply(maxAirSupply.get());
            result.setFoodLevel(20);
            return result;
        };
        return new StatusQuery(status, NO_DETAILS);
    }

    /** Mirrors Forge END order: hooks tick, then queue tick; sample is published on the next hooks tick. */
    private static void runFrame(HookRuntime runtime, AnirufQueryQueue queue, long tick) {
        runtime.tick(tick);
        queue.tick(tick);
    }

    private static Optional<HookSignalResult> latestAfterFrame(
            HookRuntime runtime, AnirufQueryQueue queue, long tick) {
        runFrame(runtime, queue, tick);
        runtime.tick(tick + 1);
        return runtime.latest();
    }

    private static void assertSignal(
            HookSignalResult signal, long sequence, long sampleTick, String dimension) {
        assertEquals(LowAirHookIds.LOW_AIR, signal.getHookId());
        assertEquals(Long.valueOf(sequence), signal.getSequence());
        assertEquals(Long.valueOf(sampleTick), signal.getSampleTick());
        assertEquals(dimension, signal.getDimensionKey());
    }

    @Test
    public void readmeTrajectory_matchesLowAirSequenceAndLatestOnNextFrame() {
        StubSession session = new StubSession();
        AnirufRef first = ref(DIMENSION);
        session.setBinding(first);
        statusReads.set(0);
        try (AnirufQueryQueue queue = new AnirufQueryQueue(session::bound)) {
            HookRuntime runtime = new HookRuntime(session, queue, countingStatus());

            for (long tick = 0; tick < 100; tick += 5) {
                airSupply.set(MAX_AIR);
                runFrame(runtime, queue, tick);
            }

            airSupply.set(61);
            assertTrue(latestAfterFrame(runtime, queue, 100).isEmpty());

            airSupply.set(60);
            HookSignalResult after105 = latestAfterFrame(runtime, queue, 105).orElseThrow();
            assertSignal(after105, 1L, 105L, DIMENSION);

            airSupply.set(0);
            assertSignal(latestAfterFrame(runtime, queue, 110).orElseThrow(), 1L, 105L, DIMENSION);

            airSupply.set(-2);
            assertSignal(latestAfterFrame(runtime, queue, 115).orElseThrow(), 1L, 105L, DIMENSION);

            maxAirSupply.set(MAX_AIR);
            airSupply.set(null);
            assertSignal(latestAfterFrame(runtime, queue, 120).orElseThrow(), 1L, 105L, DIMENSION);

            airSupply.set(119);
            assertSignal(latestAfterFrame(runtime, queue, 125).orElseThrow(), 1L, 105L, DIMENSION);

            airSupply.set(120);
            assertSignal(latestAfterFrame(runtime, queue, 130).orElseThrow(), 1L, 105L, DIMENSION);

            airSupply.set(0);
            assertSignal(latestAfterFrame(runtime, queue, 135).orElseThrow(), 2L, 135L, DIMENSION);

            int readsAfterTrajectory = statusReads.get();

            airSupply.set(0);
            runtime.tick(140);
            AnirufRef rebound = new AnirufRef(new EntityRef(playerId, DIMENSION));
            assertNotSame(first, rebound);
            session.setBinding(rebound);
            queue.tick(140);
            runtime.tick(141);
            assertTrue(runtime.latest().isEmpty());

            airSupply.set(0);
            assertSignal(latestAfterFrame(runtime, queue, 145).orElseThrow(), 3L, 145L, DIMENSION);

            assertTrue(readsAfterTrajectory >= 8);
        }
    }

    @Test
    public void sameTickRebindWithSameUuid_discardsCompletedLateResult() {
        StubSession session = new StubSession();
        AnirufRef first = ref(DIMENSION);
        session.setBinding(first);
        statusReads.set(0);
        try (AnirufQueryQueue queue = new AnirufQueryQueue(session::bound)) {
            HookRuntime runtime = new HookRuntime(session, queue, countingStatus());

            airSupply.set(60);
            assertEquals(1L, (long) latestAfterFrame(runtime, queue, 105).orElseThrow().getSequence());

            airSupply.set(0);
            runtime.tick(140);
            session.setBinding(new AnirufRef(new EntityRef(playerId, DIMENSION)));
            queue.tick(140);
            runtime.tick(141);
            assertTrue(runtime.latest().isEmpty());
        }
    }

    @Test
    public void latestCopy_mutatingReturnedValueDoesNotAffectNextRead() {
        StubSession session = new StubSession();
        session.setBinding(ref(DIMENSION));
        try (AnirufQueryQueue queue = new AnirufQueryQueue(session::bound)) {
            HookRuntime runtime = new HookRuntime(session, queue, countingStatus());
            airSupply.set(60);
            latestAfterFrame(runtime, queue, 50);

            HookSignalResult first = runtime.latest().orElseThrow();
            first.setSequence(99L);
            HookSignalResult second = runtime.latest().orElseThrow();
            assertEquals(1L, (long) second.getSequence());
        }
    }

    @Test
    public void unboundAndClosed_skipStatusSubmissions() {
        StubSession session = new StubSession();
        session.setBinding(ref(DIMENSION));
        try (AnirufQueryQueue queue = new AnirufQueryQueue(session::bound)) {
            HookRuntime runtime = new HookRuntime(session, queue, countingStatus());
            airSupply.set(60);
            latestAfterFrame(runtime, queue, 100);
            int afterSignal = statusReads.get();
            assertTrue(afterSignal >= 1);

            session.clear();
            statusReads.set(0);
            for (long tick = 101; tick <= 120; tick++) {
                runtime.tick(tick);
                queue.tick(tick);
            }
            assertEquals(0, statusReads.get());

            session.setBinding(ref(DIMENSION));
            statusReads.set(0);
            runtime.close();
            for (long tick = 121; tick <= 130; tick++) {
                runtime.tick(tick);
                queue.tick(tick);
            }
            assertEquals(0, statusReads.get());
            assertTrue(runtime.latest().isEmpty());
        }
    }

    @Test
    public void closeDoesNotCloseQueue_otherStatusQueriesStillComplete() {
        StubSession session = new StubSession();
        session.setBinding(ref(DIMENSION));
        StatusQuery status = countingStatus();
        try (AnirufQueryQueue queue = new AnirufQueryQueue(session::bound)) {
            HookRuntime runtime = new HookRuntime(session, queue, status);
            airSupply.set(60);
            latestAfterFrame(runtime, queue, 200);
            runtime.close();
            runtime.tick(201);
            runtime.close();

            var direct = queue.submit(status, new StatusParam(false));
            queue.tick(202);
            StatusResult result = direct.join();
            assertEquals(Integer.valueOf(20), result.getFoodLevel());
            assertEquals(airSupply.get(), result.getAirSupply());
        }
    }

    @Test
    public void repeatTickAfterClose_isSafe() {
        StubSession session = new StubSession();
        session.setBinding(ref(DIMENSION));
        try (AnirufQueryQueue queue = new AnirufQueryQueue(session::bound)) {
            HookRuntime runtime = new HookRuntime(session, queue, countingStatus());
            runtime.close();
            runtime.tick(1);
            runtime.tick(2);
            assertTrue(runtime.latest().isEmpty());
        }
    }
}