package mcbot.aniruf.hook.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.status.StatusQuery;
import mcbot.aniruf.status.domain.StatusParam;
import mcbot.aniruf.status.domain.StatusResult;
import mcbot.common.aniruf.AnirufParam;
import mcbot.aniruf.hook.runtime.constant.StatusSamplingLimits;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import org.junit.Test;

import static org.junit.Assert.*;

public class StatusSamplerTest {
    private final UUID playerId = UUID.randomUUID();
    private final AtomicReference<AnirufRef> binding = new AtomicReference<>();
    private final AtomicLong food = new AtomicLong(20);
    private final AtomicInteger reads = new AtomicInteger();

    private static final EntityDetailRead NO_DETAILS = new EntityDetailRead() {
        @Override public EntityGeometryView geometry(EntityRef entity) { throw new AssertionError(); }
        @Override public Optional<List<EntityEffectView>> effects(EntityRef entity) { return Optional.empty(); }
        @Override public Optional<EntityEquipmentView> equipment(EntityRef entity) { return Optional.empty(); }
        @Override public Optional<AnirufItemStackView> droppedItem(EntityRef entity) { return Optional.empty(); }
    };

    private AnirufRef ref(String dimension) {
        return new AnirufRef(new EntityRef(playerId, dimension));
    }

    private StatusQuery countingStatus() {
        AnirufStatusRead status = self -> {
            reads.incrementAndGet();
            var result = new AnirufStatusResult();
            result.setFoodLevel((int) food.get());
            result.setAirSupply(300);
            result.setMaxAirSupply(300);
            return result;
        };
        return new StatusQuery(status, NO_DETAILS);
    }

    private StatusSampler sampler(AnirufQueryQueue queue, StatusQuery status) {
        return new StatusSampler(queue, status);
    }

    private StatusSampler sampler() {
        var self = ref("overworld");
        binding.set(self);
        return sampler(new AnirufQueryQueue(() -> Optional.ofNullable(binding.get())), countingStatus());
    }

    @Test
    public void submitsAtMostEveryFiveTicksAndReturnsSampleWhenQueueCompletes() {
        var sampler = sampler();
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            sampler = new StatusSampler(queue, countingStatus());
            int submitTicks = 0;
            for (long tick = 0; tick < 20; tick++) {
                if (tick % StatusSamplingLimits.SUBMIT_INTERVAL_TICKS == 0) {
                    submitTicks++;
                }
                sampler.poll(tick, binding.get());
                queue.tick(tick);
            }
            assertTrue(submitTicks >= 4);
            assertEquals(4, reads.get());
            reads.set(0);
            long t = 100;
            sampler.poll(t, binding.get());
            queue.tick(t);
            var result = sampler.poll(t, binding.get());
            assertTrue(result.isPresent());
            assertEquals(Long.valueOf(t), result.get().getSampleTick());
            assertEquals(1, reads.get());
        }
    }

    @Test
    public void ignoresDuplicateSampleTickInSameRoundTrip() {
        binding.set(ref("overworld"));
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            var sampler = new StatusSampler(queue, countingStatus());
            long tick = 50;
            sampler.poll(tick, binding.get());
            queue.tick(tick);
            assertTrue(sampler.poll(tick, binding.get()).isPresent());
            assertTrue(sampler.poll(tick, binding.get()).isEmpty());
            reads.set(0);
        }
    }

    @Test
    public void rejectsStaleSampleOlderThanTenTicks() {
        var sampler = sampler();
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            sampler = new StatusSampler(queue, countingStatus());
            long submit = 200;
            sampler.poll(submit, binding.get());
            queue.tick(submit);
            assertTrue(sampler.poll(submit + StatusSamplingLimits.MAX_SAMPLE_AGE_TICKS + 1, binding.get()).isEmpty());
        }
    }

    @Test
    public void ignoresSampleTickNotNewerThanLastAccepted() {
        binding.set(ref("overworld"));
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            var sampler = new StatusSampler(queue, countingStatus());
            sampler.poll(100, binding.get());
            queue.tick(100);
            assertEquals(Long.valueOf(100), sampler.poll(100, binding.get()).map(StatusResult::getSampleTick).orElse(null));
            assertTrue(sampler.poll(105, binding.get()).isEmpty());
            queue.tick(105);
            assertEquals(Long.valueOf(105), sampler.poll(110, binding.get()).map(StatusResult::getSampleTick).orElse(null));
        }
    }

    @Test
    public void cancelsInFlightAfterTenTicksWithoutCompletion() {
        binding.set(ref("overworld"));
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            var sampler = new StatusSampler(queue, countingStatus());
            long submit = 300;
            sampler.poll(submit, binding.get());
            assertEquals(0, reads.get());
            for (long tick = submit + 1; tick <= submit + StatusSamplingLimits.MAX_IN_FLIGHT_AGE_TICKS; tick++) {
                assertTrue(sampler.poll(tick, binding.get()).isEmpty());
            }
            long afterTimeout = submit + StatusSamplingLimits.MAX_IN_FLIGHT_AGE_TICKS + 1;
            sampler.poll(afterTimeout, binding.get());
            reads.set(0);
            long nextSubmit = afterTimeout + StatusSamplingLimits.FAILURE_BACKOFF_TICKS;
            sampler.poll(nextSubmit, binding.get());
            queue.tick(nextSubmit);
            assertTrue(sampler.poll(nextSubmit, binding.get()).isPresent());
        }
    }

    @Test
    public void rebindWithSameUuidDiscardsLateResult() {
        var self = ref("overworld");
        binding.set(self);
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            var sampler = new StatusSampler(queue, countingStatus());
            long submit = 400;
            sampler.poll(submit, self);
            queue.tick(submit);
            var rebound = new AnirufRef(new EntityRef(playerId, "overworld"));
            assertNotSame(self, rebound);
            binding.set(rebound);
            var late = sampler.poll(submit + 1, rebound);
            assertTrue(late.isEmpty());
            reads.set(0);
            long next = submit + StatusSamplingLimits.SUBMIT_INTERVAL_TICKS;
            sampler.poll(next, rebound);
            queue.tick(next);
            assertTrue(sampler.poll(next, rebound).isPresent());
            assertEquals(1, reads.get());
        }
    }

    @Test
    public void resetCancelsInFlightAndQueueStillServesOtherQueries() {
        var self = ref("overworld");
        binding.set(self);
        var status = countingStatus();
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            var sampler = new StatusSampler(queue, status);
            sampler.poll(500, self);
            sampler.reset();
            var direct = queue.submit(status, new StatusParam(false));
            queue.tick(500);
            assertEquals(Integer.valueOf(20), direct.join().getFoodLevel());
        }
    }

    @Test
    public void dimensionChangeClearsAcceptedWatermark() {
        var overworld = ref("overworld");
        binding.set(overworld);
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            var sampler = new StatusSampler(queue, countingStatus());
            sampler.poll(600, overworld);
            queue.tick(600);
            assertTrue(sampler.poll(600, overworld).isPresent());
            var nether = ref("nether");
            binding.set(nether);
            long next = 600 + StatusSamplingLimits.SUBMIT_INTERVAL_TICKS;
            sampler.poll(next, nether);
            queue.tick(next);
            assertTrue(sampler.poll(next, nether).isPresent());
        }
    }

    @Test
    public void neverBlocksPollWhenFutureStaysIncomplete() {
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            var sampler = new StatusSampler(queue, countingStatus());
            binding.set(ref("overworld"));
            sampler.poll(700, binding.get());
            for (long tick = 701; tick < 709; tick++) {
                long start = System.nanoTime();
                assertTrue(sampler.poll(tick, binding.get()).isEmpty());
                assertTrue(System.nanoTime() - start < 50_000_000L);
            }
        }
    }

    @Test
    public void rejectionBackoffUsesFiveTickGapBeforeNextSubmit() {
        binding.set(ref("overworld"));
        AnirufParam filler = new AnirufParam() {};
        AnirufQuery<AnirufParam, StatusResult> defer = ignored -> frame -> QueryStep.defer();
        try (var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()))) {
            var blockers = new ArrayList<CompletableFuture<?>>();
            for (int i = 0; i < QueryLimits.PENDING; i++) {
                blockers.add(queue.submit(defer, filler));
            }
            var sampler = new StatusSampler(queue, countingStatus());
            long tick = 800;
            sampler.poll(tick, binding.get());
            assertEquals(0, reads.get());
            for (int i = 1; i < StatusSamplingLimits.FAILURE_BACKOFF_TICKS; i++) {
                sampler.poll(tick + i, binding.get());
                assertEquals(0, reads.get());
            }
            for (var blocked : blockers) {
                blocked.cancel(false);
            }
            queue.tick(tick + 1);
            reads.set(0);
            long after = tick + StatusSamplingLimits.FAILURE_BACKOFF_TICKS;
            sampler.poll(after, binding.get());
            queue.tick(after);
            assertTrue(sampler.poll(after, binding.get()).isPresent());
            assertTrue(reads.get() >= 1);
        }
    }
}