package mcbot.attention.wake;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import mcbot.attention.wake.constant.WakeLimits;
import mcbot.attention.wake.domain.WakeProposal;
import mcbot.attention.wake.domain.WakeSignal;
import mcbot.attention.wake.enums.WakeDecision;
import org.junit.Test;

public class WakeRuntimeTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    private final WakeSourceRegistry registry = WakeSourceRegistry.scan(WakeTestSources.AttentionSources.class);

    @Test
    public void emitAndTickDrainSortedAndReturnEachProposalOnce() {
        WakeRuntime runtime = new WakeRuntime(registry, 16);
        runtime.setScope(OVERWORLD, 3);
        runtime.emit(signal("test.low", 5, "l", 200));
        runtime.emit(signal("test.urgent", 5, "u", 150));
        runtime.emit(signal("test.plain", 5, "n", 200));

        var ready = runtime.tick(5);
        assertEquals(List.of("u", "n", "l"), ready.stream().map(WakeProposal::getEventId).toList());
        assertEquals(0, runtime.queuedCount());
        assertTrue(runtime.tick(5).isEmpty());
        assertTrue(runtime.poll(6).isEmpty());
        assertEquals(3, runtime.count(WakeDecision.ACCEPTED));

        runtime.emit(signal("test.plain", 7, "dup", 100));
        runtime.emit(signal("test.plain", 7, "dup", 120));
        var merged = runtime.tick(7);
        assertEquals(1, merged.size());
        assertEquals(1, merged.get(0).getMergedCount());
        assertEquals(120L, merged.get(0).getExpiresTick());
        assertEquals(1, runtime.count(WakeDecision.MERGED));
    }

    @Test
    public void queueIsBoundedAndDropsWithoutBlocking() {
        WakeRuntime runtime = new WakeRuntime(registry, 2);
        runtime.setScope(OVERWORLD, 1);
        runtime.emit(signal("test.plain", 10, "e1"));
        runtime.emit(signal("test.plain", 10, "e2"));
        runtime.emit(signal("test.plain", 10, "e3"));
        runtime.emit(null);

        assertEquals(1, runtime.count(WakeDecision.DROPPED_QUEUE_FULL));
        assertEquals(1, runtime.count(WakeDecision.REJECTED_INVALID));
        assertEquals(2, runtime.queuedCount());
        assertEquals(2, runtime.queueCapacity());

        var ready = runtime.tick(10);
        assertEquals(List.of("e1", "e2"), ready.stream().map(WakeProposal::getEventId).toList());
        assertEquals(0, runtime.queuedCount());
        assertEquals(2, runtime.count(WakeDecision.ACCEPTED));
    }

    @Test
    public void concurrentEmitsStayBoundedAndAccounted() throws Exception {
        WakeRuntime runtime = new WakeRuntime(registry, 8);
        runtime.setScope(OVERWORLD, 1);
        int threads = 4;
        int perThread = 50;
        int total = threads * perThread;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        try {
            for (int t = 0; t < threads; t++) {
                int thread = t;
                pool.execute(() -> {
                    try {
                        start.await();
                        for (int i = 0; i < perThread; i++) {
                            runtime.emit(signal("test.plain", 10, "t" + thread + "-" + i, 100));
                        }
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertTrue(done.await(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }

        int queued = runtime.queuedCount();
        int dropped = runtime.count(WakeDecision.DROPPED_QUEUE_FULL);
        assertTrue(queued <= 8);
        assertEquals(total, queued + dropped);
        assertEquals(queued, runtime.tick(10).size());
    }

    @Test
    public void validatesScopeAndInheritsUnspecifiedScope() {
        WakeRuntime runtime = new WakeRuntime(registry, 16);
        runtime.emit(signal("test.plain", 1, "unbound"));
        assertTrue(runtime.tick(1).isEmpty());
        assertEquals(1, runtime.count(WakeDecision.REJECTED_SCOPE));

        runtime.setScope(OVERWORLD, 3);
        runtime.emit(new WakeSignal("test.plain", 2, 3, NETHER, null, null, "bad-dim", "r", 50, null, "ev"));
        runtime.emit(new WakeSignal("test.plain", 2, 4, OVERWORLD, null, null, "bad-gen", "r", 50, null, "ev"));
        runtime.emit(new WakeSignal("test.plain", 2, 3, OVERWORLD, null, null, "ok", "r", 50, null, "ev"));
        runtime.emit(signal("test.plain", 2, "inherit", 50));

        var ready = runtime.tick(2);
        assertEquals(2, ready.size());
        Map<String, WakeProposal> byEvent = ready.stream()
                .collect(Collectors.toMap(WakeProposal::getEventId, Function.identity()));
        assertEquals(OVERWORLD, byEvent.get("ok").getDimensionKey());
        assertEquals(3L, byEvent.get("ok").getBindingGeneration());
        assertEquals(OVERWORLD, byEvent.get("inherit").getDimensionKey());
        assertEquals(3L, byEvent.get("inherit").getBindingGeneration());
        assertEquals(3, runtime.count(WakeDecision.REJECTED_SCOPE));
    }

    @Test
    public void setScopeClearsQueueAdvancesEpochAndRejectsOldScope() {
        WakeRuntime runtime = new WakeRuntime(registry, 16);
        runtime.setScope(OVERWORLD, 3);
        long firstEpoch = runtime.epoch();
        runtime.emit(signal("test.plain", 10, "pending", 50));
        assertEquals(1, runtime.queuedCount());

        runtime.setScope(NETHER, 4);
        assertEquals(firstEpoch + 1, runtime.epoch());
        assertEquals(0, runtime.queuedCount());
        assertEquals(NETHER, runtime.dimensionKey());
        assertEquals(4L, runtime.bindingGeneration());
        assertTrue(runtime.tick(10).isEmpty());
        assertEquals(0, runtime.count(WakeDecision.ACCEPTED));

        runtime.emit(new WakeSignal("test.plain", 11, 3, OVERWORLD, null, null, "late", "r", 50, null, "ev"));
        assertTrue(runtime.tick(11).isEmpty());
        assertEquals(1, runtime.count(WakeDecision.REJECTED_SCOPE));

        runtime.emit(new WakeSignal("test.plain", 11, 4, NETHER, null, null, "fresh", "r", 50, null, "ev"));
        var ready = runtime.tick(11);
        assertEquals(1, ready.size());
        assertEquals("fresh", ready.get(0).getEventId());

        runtime.unbind();
        assertFalse(runtime.isBound());
        assertEquals(null, runtime.dimensionKey());
        assertEquals(0L, runtime.bindingGeneration());
        runtime.emit(signal("test.plain", 12, "after-unbind", 50));
        assertTrue(runtime.tick(12).isEmpty());
        assertEquals(2, runtime.count(WakeDecision.REJECTED_SCOPE));
    }

    @Test
    public void tickRejectsExpiredSignalsAndReturnsProposalsOnce() {
        WakeRuntime runtime = new WakeRuntime(registry, 16);
        runtime.setScope(OVERWORLD, 1);
        runtime.emit(new WakeSignal("test.plain", 10, 0, null, null, null, "e1", "r", 15, null, "ev"));
        var ready = runtime.tick(10);
        assertEquals(1, ready.size());
        assertEquals("e1", ready.get(0).getEventId());
        assertTrue(runtime.poll(10).isEmpty());
        assertTrue(runtime.tick(11).isEmpty());

        runtime.emit(new WakeSignal("test.plain", 16, 0, null, null, null, "expired", "r", 16, null, "ev"));
        assertTrue(runtime.tick(16).isEmpty());
        assertEquals(1, runtime.count(WakeDecision.REJECTED_STALE));

        runtime.emit(new WakeSignal("test.plain", 16, 0, null, null, null, "default-ttl", "r", 0, null, "ev"));
        var defaultTtl = runtime.tick(17);
        assertEquals(1, defaultTtl.size());
        assertEquals(17L + WakeLimits.DEFAULT_TTL_TICKS, defaultTtl.get(0).getExpiresTick());
    }

    @Test
    public void resetClearsEverythingAndCloseIsIdempotent() {
        WakeRuntime runtime = new WakeRuntime(registry, 8);
        runtime.setScope(OVERWORLD, 2);
        runtime.emit(signal("test.plain", 10, "pending"));
        long beforeReset = runtime.epoch();
        runtime.reset();
        assertTrue(runtime.epoch() > beforeReset);
        assertEquals(0, runtime.queuedCount());
        assertFalse(runtime.isBound());
        assertEquals(null, runtime.dimensionKey());
        assertEquals(0L, runtime.bindingGeneration());
        for (WakeDecision decision : WakeDecision.values()) {
            assertEquals(0, runtime.count(decision));
        }
        assertTrue(runtime.decisionCounts().keySet().containsAll(List.of(WakeDecision.values())));
        assertTrue(runtime.tick(10).isEmpty());

        runtime.emit(signal("test.plain", 10, "unbound-after-reset"));
        assertTrue(runtime.tick(10).isEmpty());
        assertEquals(1, runtime.count(WakeDecision.REJECTED_SCOPE));

        runtime.setScope(OVERWORLD, 2);
        runtime.emit(signal("test.plain", 11, "pending-before-close"));
        runtime.close();
        runtime.close();
        assertTrue(runtime.isClosed());
        assertEquals(0, runtime.queuedCount());
        assertEquals(0, runtime.activeProposalCount());
        assertTrue(runtime.tick(11).isEmpty());
        runtime.emit(signal("test.plain", 11, "after-close"));
        assertEquals(1, runtime.count(WakeDecision.REJECTED_CLOSED));
        assertEquals(0, runtime.queuedCount());
    }

    @Test
    public void revokeDelegatesAndDiagnosticsTrackDecisions() {
        WakeRuntime runtime = new WakeRuntime(registry, 8);
        runtime.setScope(OVERWORLD, 1);
        assertEquals(0, runtime.revoke("test.plain", null, null));
        assertEquals(0, runtime.revokeEvent("missing"));
        assertEquals(0, runtime.revokedCount());
        assertEquals(0, runtime.expiredCount());
        Map<WakeDecision, Integer> counts = runtime.decisionCounts();
        assertEquals(WakeDecision.values().length, counts.size());
        assertTrue(counts.values().stream().allMatch(value -> value == 0));
    }

    private static WakeSignal signal(String sourceId, long serverTick, String eventId) {
        return signal(sourceId, serverTick, eventId, 0);
    }

    private static WakeSignal signal(String sourceId, long serverTick, String eventId, long expiresTick) {
        return new WakeSignal(sourceId, serverTick, 0, null, null, null, eventId, "reason", expiresTick, null,
                "evidence");
    }
}
