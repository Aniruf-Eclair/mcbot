package mcbot.lua.task;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import mcbot.lua.runtime.RestrictedLuaRunner;

import static org.junit.Assert.*;

public class LuaTaskQueueTest {
    private final LinkedBlockingQueue<LuaTaskQueue.Snapshot> terminals = new LinkedBlockingQueue<>();
    private final CountDownLatch started = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private final AtomicReference<Thread> worker = new AtomicReference<>();
    private final AtomicInteger runs = new AtomicInteger();

    @Test
    public void firstPermanentlySupersedesTheRunningProgram() throws Exception {
        try (var queue = controlledQueue()) {
            var slow = queue.submit("slow", "ctx");
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var urgent = queue.submitAll(
                    List.of(new LuaTaskQueue.Submission<>("fast", "ctx")),
                    LuaTaskQueue.Priority.FIRST,
                    (context, receipt) -> {});
            assertEquals(slow.id(), urgent.terminated().id());
            assertTrue(urgent.terminated().superseded());
            assertEquals(urgent.terminated(), terminal());
            assertEquals(urgent.queued().get(0).id(), terminal().id());
            awaitWorkerExit();
            assertEquals(urgent.terminated(), queue.resume(slow.id()).orElseThrow());
            assertFalse(queue.hasActiveProgram());
            assertTrue(queue.view().interrupted().isEmpty());
            assertEquals(2, runs.get());
            assertTrue(terminals.isEmpty());
        }
    }

    @Test
    public void lateReturnCannotCompleteACancelledProgram() throws Exception {
        try (var queue = controlledQueue()) {
            var slow = queue.submit("slow", null);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var next = queue.submit("fast", null);
            assertEquals("cancelled", queue.cancel(slow.id()).orElseThrow().status());
            assertEquals(queue.cancel(slow.id()).orElseThrow(), terminal());
            assertEquals(next.id(), terminal().id());
            awaitWorkerExit();
            assertTrue(terminals.isEmpty());
        }
    }

    @Test
    public void pauseDoesNotEndTheProgramAndResumesItsExistingWorker() throws Exception {
        try (var queue = controlledQueue()) {
            var slow = queue.submit("slow", null);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var paused = queue.interrupt(slow.id(), "paused").orElseThrow();
            assertEquals("interrupted", paused.status());
            assertEquals(List.of(paused), queue.view().interrupted());
            assertFalse(queue.hasActiveProgram());
            release.countDown();
            var other = queue.submit("fast", null);
            assertEquals(other.id(), terminal().id());
            assertTrue(terminals.isEmpty());
            queue.resume(slow.id());
            var resumed = terminal();
            assertEquals(slow.id(), resumed.id());
            assertEquals("completed", resumed.status());
            assertEquals("resumed", resumed.result().getAsString());
            assertEquals(2, runs.get());
            assertTrue(terminals.isEmpty());
        }
    }

    @Test
    public void closingCancelsRunningAndPausedProgramsOnce() throws Exception {
        try (var queue = controlledQueue()) {
            var slow = queue.submit("slow", null);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var queued = queue.submit("fast", null);
            queue.interrupt(queued.id(), "paused");
            queue.close();
            assertEquals(slow.id(), terminal().id());
            assertEquals("cancelled", terminal().status());
            awaitWorkerExit();
            assertEquals(1, runs.get());
            assertTrue(terminals.isEmpty());
        }
    }

    @Test
    public void instructionCheckpointsStopARealLuaLoopWhenCancelled() throws Exception {
        var runner = new RestrictedLuaRunner<String>();
        try (var queue = LuaTaskQueues.<String>serial(Map.of(), terminals::add,
                (source, context, gate, trace) -> runner.run(source, context, new LuaTaskQueue.Gate() {
                    private int checks;

                    @Override
                    public String state() {
                        return gate.state();
                    }

                    @Override
                    public void checkpoint() throws InterruptedException {
                        if (++checks == 100) {
                            worker.set(Thread.currentThread());
                            started.countDown();
                            release.await(5, TimeUnit.SECONDS);
                        }
                        gate.checkpoint();
                    }
                }, trace), null, null)) {
            var loop = queue.submit("while true do end", null);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            queue.cancel(loop.id());
            awaitWorkerExit();
            assertEquals("cancelled", terminal().status());
            assertTrue(terminals.isEmpty());
        }
    }

    @Test
    public void failedRegistrationDoesNotPreemptTheRunningProgram() throws Exception {
        try (var queue = controlledQueue()) {
            var slow = queue.submit("slow", null);
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertThrows(IllegalStateException.class, () -> queue.submitAll(
                    List.of(new LuaTaskQueue.Submission<>("fast", "ctx")),
                    LuaTaskQueue.Priority.FIRST,
                    (context, receipt) -> { throw new IllegalStateException("cannot register"); }));
            assertEquals(slow.id(), queue.view().current().id());
            assertTrue(queue.view().queued().isEmpty());
            release.countDown();
            assertEquals("completed", terminal().status());
            assertEquals(1, runs.get());
        }
    }

    @Test
    public void explicitRunnerCanReturnNullAndCompletesOnlyOnce() throws Exception {
        try (var queue = LuaTaskQueues.serial(Map.of(), terminals::add,
                (source, context, gate, trace) -> null, null, null)) {
            queue.submit("ignored", null);
            var done = terminal();
            assertEquals("completed", done.status());
            assertNull(done.result());
            assertEquals(done, queue.cancel(done.id()).orElseThrow());
            assertFalse(queue.hasActiveProgram());
            assertTrue(terminals.isEmpty());
        }
    }

    private LuaTaskQueue<String> controlledQueue() {
        return LuaTaskQueues.serial(Map.of(), terminals::add, (source, context, gate, trace) -> {
            runs.incrementAndGet();
            if (!source.equals("slow")) return JsonNull.INSTANCE;
            worker.set(Thread.currentThread());
            started.countDown();
            try {
                assertTrue(release.await(5, TimeUnit.SECONDS));
                gate.checkpoint();
                return new JsonPrimitive("resumed");
            } catch (InterruptedException stopped) {
                // Simulate an injected runner which returns a value even after permanent cancellation.
                return new JsonPrimitive("late");
            }
        }, null, null);
    }

    private LuaTaskQueue.Snapshot terminal() throws InterruptedException {
        var result = terminals.poll(5, TimeUnit.SECONDS);
        assertNotNull("missing terminal result", result);
        return result;
    }

    private void awaitWorkerExit() throws InterruptedException {
        worker.get().join(5000);
        assertFalse(worker.get().isAlive());
    }
}
