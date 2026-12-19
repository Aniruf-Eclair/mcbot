package mcbot.aniruf.query;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.common.aniruf.AnirufParam;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.server.ServerIdleWindow;
import org.junit.Test;

import static org.junit.Assert.*;

public class AnirufQueryQueueTest {
    private final AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "overworld"));
    private final AtomicReference<AnirufRef> binding = new AtomicReference<>(self);
    private final AtomicLong clock = new AtomicLong();
    private final AnirufParam input = new AnirufParam() {};
    private final AnirufQuery<AnirufParam, AnirufStatusResult> light =
            ignored -> frame -> QueryStep.ready(status(5));

    private AnirufQueryQueue queue(int budget) {
        return new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()), 1, 1, budget,
                Duration.ofNanos(10), clock::get);
    }

    private static AnirufStatusResult status(int food) {
        var result = new AnirufStatusResult();
        result.setFoodLevel(food);
        return result;
    }

    private static void failed(CompletableFuture<?> future, Class<? extends Throwable> type) {
        assertTrue(future.isCompletedExceptionally());
        assertTrue(type.isInstance(assertThrows(CompletionException.class, future::join).getCause()));
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(3, TimeUnit.SECONDS));
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure);
        }
    }

    private static ServerIdleWindow idle(long tick, boolean available) {
        return new ServerIdleWindow() {
            @Override public long tick() { return tick; }
            @Override public boolean hasTime() { return available; }
        };
    }

    @Test public void idleOnlySamplesCurrentRunningRequestsAndResetsOnLifecycleChanges() {
        var calls = new ArrayList<String>();
        var session = new QueryPrefetch() {
            @Override public void prefetch(QueryFrame frame) { calls.add("background"); }
            @Override public void reset() { calls.add("reset"); }
        };
        var sampler = new QuerySampler<AnirufStatusResult>() {
            @Override public QueryStep<AnirufStatusResult> sample(QueryFrame frame) { return QueryStep.defer(); }
            @Override public void prefetch(QueryFrame frame) { calls.add("pending"); }
        };
        var queue = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()), session);
        try (queue) {
            var pending = queue.submit(ignored -> sampler, input);
            queue.tick(1);
            calls.clear();
            queue.onIdle(idle(1, false));
            queue.onIdle(idle(2, true));
            assertTrue(calls.isEmpty());
            queue.onIdle(idle(1, true));
            queue.onIdle(idle(1, true));
            assertEquals(java.util.List.of("pending", "background"), calls);
            assertTrue(pending.cancel(false));
            queue.tick(2);
            queue.onIdle(idle(2, true));
            assertEquals(java.util.List.of("pending", "background", "background"), calls);
            queue.tick(3);
            binding.set(new AnirufRef(self.entity()));
            queue.onIdle(idle(3, true));
            calls.clear();
            queue.tick(4);
            binding.set(null);
            queue.tick(5);
            queue.onIdle(idle(5, true));
            assertEquals(java.util.List.of("reset", "reset"), calls);
        }
        queue.onIdle(idle(5, true));
        assertEquals("reset", calls.get(2));
        assertEquals(3, calls.size());
    }

    @Test
    public void oneReadPerTickAndKeyEvenAcrossIndependentRequests() {
        var reads = new AtomicInteger();
        var escaped = new AtomicReference<QueryFrame>();
        AnirufQuery<AnirufParam, AnirufStatusResult> query = ignored -> frame -> {
            escaped.set(frame);
            assertSame(self, frame.self());
            assertEquals("same", frame.read(String.class, "food", () -> "same"));
            return QueryStep.ready(status(frame.read(Integer.class, "food", reads::incrementAndGet)));
        };
        try (var queue = queue(10)) {
            var a = queue.submit(query, input);
            var b = queue.submit(query, input);
            queue.tick(1);
            assertEquals(Integer.valueOf(1), a.join().getFoodLevel());
            assertEquals(a.join(), b.join());
            assertThrows(AnirufException.class, () -> escaped.get().read(Integer.class, "food", reads::incrementAndGet));
            var c = queue.submit(query, input);
            queue.tick(1);
            assertFalse(c.isDone());
            queue.tick(2);
            assertEquals(Integer.valueOf(2), c.join().getFoodLevel());
        }
    }

    @Test
    public void rotatesSlicesAndEnforcesBothBudgets() {
        try (var queue = queue(2)) {
            var slices = new ArrayList<Long>();
            var large = queue.submit(ignored -> frame -> {
                slices.add(frame.tick());
                assertTrue(frame.tryAcquire(frame.remaining()));
                assertFalse(frame.tryAcquire(1));
                return slices.size() < 2 ? QueryStep.defer() : QueryStep.ready(status(8));
            }, input);
            var small = queue.submit(light, input);
            queue.tick(1);
            assertFalse(small.isDone());
            queue.tick(2);
            assertTrue(small.isDone());
            assertTrue(large.isDone());
            assertEquals(java.util.List.of(1L, 2L), slices);
        }
        try (var queue = queue(1024)) {
            queue.submit(ignored -> frame -> {
                assertEquals(QueryLimits.UNITS_PER_REQUEST, frame.remaining());
                assertTrue(frame.tryAcquire(frame.remaining()));
                return QueryStep.defer();
            }, input);
            var small = queue.submit(light, input);
            queue.tick(1);
            assertTrue(small.isDone());
        }
    }

    @Test(timeout = 5000)
    public void slowWorkerDoesNotHoldLightReadsAndOverloadNeverRunsOnTick() {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var tickThread = Thread.currentThread();
        var completions = new AtomicInteger();
        try (var queue = queue(10)) {
            var slow = queue.submit(ignored -> frame -> QueryStep.compute(7, food -> {
                assertNotSame(tickThread, Thread.currentThread());
                entered.countDown();
                await(release);
                return status(food);
            }), input);
            slow.thenRun(completions::incrementAndGet);
            queue.tick(1);
            await(entered);
            AnirufQuery<AnirufParam, AnirufStatusResult> heavy =
                    ignored -> frame -> QueryStep.compute(1, AnirufQueryQueueTest::status);
            var waiting = queue.submit(heavy, input);
            var excess = queue.submit(heavy, input);
            var small = queue.submit(light, input);
            queue.tick(2);
            assertTrue(small.isDone());
            assertFalse(slow.isDone());
            assertFalse(waiting.isDone());
            failed(excess, RejectedExecutionException.class);
            waiting.cancel(false);
            var replacement = queue.submit(heavy, input);
            queue.tick(3);
            assertFalse(replacement.isDone());
            release.countDown();
            for (int tick = 4; !replacement.isDone(); tick++) {
                queue.tick(tick);
                Thread.yield();
            }
            assertEquals(Integer.valueOf(7), slow.join().getFoodLevel());
            assertEquals(1, completions.get());
        } finally {
            release.countDown();
        }
    }

    @Test(timeout = 5000)
    public void emptyProbeResumesItsCursorAndSuccessfulProbeFinishesOnTheTickThread() throws Exception {
        var owner = Thread.currentThread();
        var slices = new ArrayList<Long>();
        AnirufQuery<AnirufParam, AnirufStatusResult> query = ignored -> frame -> {
            assertSame(owner, Thread.currentThread());
            slices.add(frame.tick());
            return QueryStep.probe(slices.size(), count -> {
                assertNotSame(owner, Thread.currentThread());
                return count == 1 ? Optional.empty() : Optional.of(status(count));
            });
        };
        try (var queue = queue(10)) {
            var result = queue.submit(query, input);
            var completedOn = result.thenApply(ignored -> Thread.currentThread());
            for (int tick = 1; !result.isDone(); tick++) {
                queue.tick(tick);
                Thread.sleep(1);
            }
            assertEquals(Integer.valueOf(2), result.join().getFoodLevel());
            assertSame(owner, completedOn.join());
            assertEquals(2, slices.size());
            assertTrue(slices.get(0) < slices.get(1));
        }
    }

    @Test
    public void probeCannotResumeAfterRebindingTimeoutOrCancellation() {
        var slices = new AtomicInteger();
        AnirufQuery<AnirufParam, AnirufStatusResult> query = ignored -> frame ->
                QueryStep.probe(slices.incrementAndGet(), count -> Optional.empty());
        try (var queue = queue(10)) {
            var stale = queue.submit(query, input);
            queue.tick(1);
            binding.set(new AnirufRef(self.entity()));
            queue.tick(2);
            failed(stale, AnirufException.class);
            var expired = queue.submit(query, input);
            queue.tick(3);
            clock.set(10);
            queue.tick(4);
            failed(expired, TimeoutException.class);
            var cancelled = queue.submit(query, input);
            queue.tick(5);
            cancelled.cancel(false);
            queue.tick(6);
            assertTrue(cancelled.isCancelled());
            assertEquals(3, slices.get());
        }
    }

    @Test
    public void sameUuidRebindDimensionChangeAndOfflineInvalidateAllOldWork() {
        try (var queue = queue(10)) {
            var late = queue.submit(ignored -> frame -> QueryStep.compute(3, AnirufQueryQueueTest::status), input);
            queue.tick(1);
            binding.set(new AnirufRef(self.entity()));
            var current = queue.submit(light, input);
            queue.tick(1);
            failed(late, AnirufException.class);
            assertTrue(current.isDone());
            var old = queue.submit(light, input);
            binding.set(new AnirufRef(new EntityRef(self.uuid(), "nether")));
            queue.tick(2);
            failed(old, AnirufException.class);
            var offline = queue.submit(light, input);
            binding.set(null);
            queue.tick(3);
            failed(offline, AnirufException.class);
            failed(queue.submit(light, input), AnirufException.class);
            binding.set(self);
            var lostDuringSample = queue.submit(ignored -> frame -> {
                binding.set(null);
                return QueryStep.ready(status(1));
            }, input);
            queue.tick(4);
            failed(lostDuringSample, AnirufException.class);
        }
    }

    @Test(timeout = 5000)
    public void failedExpiredAndCancelledWorkReleasesCapacity() {
        try (var queue = queue(10)) {
            var pending = new ArrayList<CompletableFuture<?>>();
            for (int i = 0; i < QueryLimits.PENDING; i++) pending.add(queue.submit(light, input));
            failed(queue.submit(light, input), RejectedExecutionException.class);
            pending.forEach(future -> future.cancel(false));
            var expired = queue.submit(light, input);
            clock.set(10);
            var failedSample = queue.submit(ignored -> frame -> { throw new IllegalStateException(); }, input);
            var failedWork = queue.submit(ignored -> frame -> QueryStep.compute(1, value -> {
                throw new ArithmeticException();
            }), input);
            var ok = queue.submit(light, input);
            queue.tick(1);
            failed(expired, TimeoutException.class);
            failed(failedSample, IllegalStateException.class);
            assertTrue(ok.isDone());
            for (int tick = 2; !failedWork.isDone(); tick++) {
                queue.tick(tick);
                Thread.yield();
            }
            failed(failedWork, ArithmeticException.class);
            var deferred = queue.submit(ignored -> frame -> QueryStep.defer(), input);
            queue.tick(100000);
            clock.addAndGet(10);
            queue.tick(100001);
            failed(deferred, TimeoutException.class);
        }
    }

    @Test
    public void closeInterruptsOutstandingWorkersAndRejectsNewSubmissions() {
        var queue = queue(10);
        var entered = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        var slow = queue.submit(ignored -> frame -> QueryStep.compute(1, value -> {
            entered.countDown();
            try {
                Thread.sleep(3000);
            } catch (InterruptedException expected) {
                interrupted.countDown();
            }
            return status(value);
        }), input);
        queue.tick(1);
        await(entered);
        var queued = queue.submit(light, input);
        queue.close();
        queue.close();
        await(interrupted);
        assertTrue(slow.isCancelled());
        assertTrue(queued.isCancelled());
        failed(queue.submit(light, input), AnirufException.class);
    }
}
