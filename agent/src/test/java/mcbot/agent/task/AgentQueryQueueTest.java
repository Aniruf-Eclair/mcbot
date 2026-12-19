package mcbot.agent.task;

import mcbot.agent.AgentTest;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

public class AgentQueryQueueTest extends AgentTest {
    @Test(timeout = 10000)
    public void closeInterruptsCurrentAndDiscardsWaitingAndFutureWork() throws Exception {
        var started = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        var pendingRan = new AtomicBoolean();
        try (var queue = new AgentQueryQueue()) {
            queue.submit(() -> {
                started.countDown();
                try {
                    new CountDownLatch(1).await();
                } catch (InterruptedException stopped) {
                    interrupted.countDown();
                }
            });
            assertTrue(started.await(3, SECONDS));
            queue.submit(() -> pendingRan.set(true));
            queue.close();
            queue.submit(() -> pendingRan.set(true));
            assertTrue(interrupted.await(3, SECONDS));
            assertFalse(pendingRan.get());
        }
    }

    @Test(timeout = 10000)
    public void localPlanningDoesNotHoldThePublicQueryLane() throws Exception {
        var planning = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var publicReply = new CountDownLatch(1);
        var committed = new CountDownLatch(1);
        try (var owner = new AgentQueryQueue(); var compactions = new AgentCompactionQueue(owner)) {
            compactions.submitIdle(() -> {
                planning.countDown();
                try {
                    return release.await(3, SECONDS) ? committed::countDown : null;
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            });
            try {
                assertTrue(planning.await(3, SECONDS));
                owner.submit(publicReply::countDown);
                assertTrue(publicReply.await(3, SECONDS));
                assertEquals(1, committed.getCount());
            } finally {
                release.countDown();
            }
            assertTrue(committed.await(3, SECONDS));
        }
    }

    @Test(timeout = 10000)
    public void startsAgainAfterFailureAndAtIdleHandoff() throws Exception {
        List<Integer> seen = new CopyOnWriteArrayList<>();
        try (var queue = new AgentQueryQueue()) {
            queue.submit(() -> { throw new AssertionError("simulated failure"); });
            for (int i = 0; i < 100; i++) {
                int ticket = i;
                var done = new CountDownLatch(1);
                queue.submit(() -> {
                    seen.add(ticket);
                    done.countDown();
                });
                assertTrue(done.await(3, SECONDS));
                assertEquals(ticket, seen.get(ticket).intValue());
            }
        }
    }
}
