package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.constant.NavigationLimits.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.posture.domain.PostureParam;
import mcbot.aniruf.posture.domain.PostureResult;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.server.ServerIdleWindow;
import org.junit.Test;

public class TerrainPrefetchTest {
    private static final NavigationBounds FULL = new NavigationBounds(16, 3, 3, 8192);

    private static ServerIdleWindow idle(long tick, boolean available) {
        return new ServerIdleWindow() {
            @Override public long tick() { return tick; }
            @Override public boolean hasTime() { return available; }
        };
    }

    private static CompletableFuture<PostureResult> sample(TestTerrain world, NavigationBounds bounds,
            Function<TerrainSnapshot, PostureResult> calculate) {
        world.tracked = true;
        return world.queue.submit(ignored -> world.sampler.prepare(bounds, calculate), new PostureParam(false));
    }

    private static PostureResult count(TerrainSnapshot snapshot) {
        return new PostureResult(snapshot.getSampling().getUnknownCells().longValue(), null, null);
    }

    @Test public void fullSquareFitsWithoutSlackAndReadAheadCutsForegroundWork() throws Exception {
        for (boolean available : List.of(false, true)) {
            try (var world = new TestTerrain()) {
                var request = sample(world, FULL, TerrainPrefetchTest::count);
                int tickReads = 0, idleReads = 0, slices = 0;
                while (world.columns.size() < 1225) {
                    assertTrue(++slices <= 103);
                    int before = world.columns.size();
                    world.queue.tick(++world.tick);
                    int atEnd = world.columns.size();
                    assertTrue(atEnd - before <= COLUMNS_PER_SLICE);
                    tickReads += atEnd - before;
                    world.queue.onIdle(idle(world.tick, available));
                    int extra = world.columns.size() - atEnd;
                    assertTrue(extra <= (available ? IDLE_COLUMNS : 0));
                    idleReads += extra;
                }
                world.await(request);
                assertEquals(1225, world.columns.size());
                assertEquals(15925, world.cells);
                assertEquals(world.cells, world.shapes);
                assertEquals(1225, tickReads + idleReads);
                if (available) {
                    assertTrue(tickReads < 300);
                    assertTrue(slices <= 21);
                } else {
                    assertEquals(1225, tickReads);
                    assertEquals(103, slices);
                }
                System.out.printf("35x35x13 idle=%s slices=%d tickColumns=%d idleColumns=%d%n",
                        available, slices, tickReads, idleReads);
            }
        }
    }

    @Test public void reusesOnlyStableKnownColumnsAndRechecksAfterReload() throws Exception {
        try (var world = new TestTerrain()) {
            var dynamic = new Coords(1, 64, 1);
            var missing = new Coords(-1, 64, 0);
            world.volatileShapes.add(dynamic);
            world.unloaded.add(missing);
            var first = world.await(sample(world, TestTerrain.BOUNDS, TerrainPrefetchTest::count));
            assertEquals(1L, first.getSampleTick().longValue());
            assertEquals(81, world.columns.size());
            world.columns.clear();
            world.unloaded.clear();
            var second = world.await(sample(world, TestTerrain.BOUNDS, TerrainPrefetchTest::count));
            assertEquals(0L, second.getSampleTick().longValue());
            assertEquals(List.of(new Coords(-1, 60, 0), new Coords(1, 60, 1)), world.columns);
        }
    }

    @Test public void invalidatedWorkerResultIsDiscardedAndOnlyDirtyColumnIsReread() throws Exception {
        try (var world = new TestTerrain()) {
            var first = new CountDownLatch(1);
            var attempts = new AtomicInteger();
            var request = sample(world, TestTerrain.BOUNDS, snapshot -> {
                assertNotSame(world.server, Thread.currentThread());
                attempts.incrementAndGet();
                first.countDown();
                return count(snapshot);
            });
            for (int i = 0; i < 7; i++) world.queue.tick(++world.tick);
            assertTrue(first.await(2, TimeUnit.SECONDS));
            var changed = new Coords(0, 60, 0);
            world.versions.put(changed, 1);
            world.unloaded.add(changed);
            assertEquals(1L, world.await(request).getSampleTick().longValue());
            assertEquals(2, attempts.get());
            assertEquals(82, world.columns.size());
            assertEquals(changed, world.columns.get(81));
        }
    }

    @Test public void motionDropsTheOldFootprintAndCancellationEndsReadAhead() throws Exception {
        try (var world = new TestTerrain()) {
            var request = sample(world, TestTerrain.BOUNDS, snapshot -> {
                assertEquals(24.5, snapshot.getSampling().getStart().x(), .0001);
                return count(snapshot);
            });
            world.queue.tick(++world.tick);
            world.body = new Box3d(24.2, 64, .2, 24.8, 65.8, .8);
            world.queue.onIdle(idle(world.tick, true));
            assertEquals(12, world.columns.size());
            world.await(request);
            assertEquals(12 + 81, world.columns.size());
            var cancelled = sample(world, FULL, TerrainPrefetchTest::count);
            world.queue.tick(++world.tick);
            assertTrue(cancelled.cancel(false));
            int before = world.columns.size();
            world.queue.onIdle(idle(world.tick, true));
            assertEquals(before, world.columns.size());
        }
    }
}
