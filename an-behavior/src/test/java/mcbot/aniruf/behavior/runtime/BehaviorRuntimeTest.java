package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.runtime.WalkSession.WORLD;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.behavior.move.constant.MoveLimits;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.behavior.move.domain.MoveTicket;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.terrain.domain.Sampling;
import mcbot.aniruf.navigation.traversal.enums.Movement;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import org.junit.Test;

public class BehaviorRuntimeTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);

    private static RouteResult direct(Vec3d target) {
        var line = List.of(new RouteStep(START, target, Movement.WALK));
        return new RouteResult(null, SearchStatus.REACHED, 0, Set.of(), 1., line, line);
    }

    private static MoveOutcome outcome(MoveTicket ticket) {
        var result = ticket.getCompletion().toCompletableFuture();
        return result.isDone() ? result.join().getOutcome() : null;
    }

    @Test public void plansOnceAndUsesObservedFeetRatherThanThePlannedEndpoint() {
        var plans = new AtomicInteger();
        try (var world = new WalkSession(param -> {
            plans.incrementAndGet();
            assertEquals(0, param.getBounds().getVerticalRadius().intValue());
            assertEquals(0, param.getBounds().getMaxDrop().intValue());
            return frame -> frame.tick() < 10 ? QueryStep.defer() : QueryStep.ready(direct(param.getTarget()));
        })) {
            world.yaw = 90;
            var ticket = world.move(3.5);
            for (int i = 0; i < 10; i++) {
                world.frame();
                assertTrue(world.control.neutral());
                assertEquals(0, world.turns);
            }
            world.frame();
            assertTrue(world.control.neutral());
            assertEquals(1, world.turns);
            for (int i = 0; i < 5; i++) world.frame();
            assertEquals(1, world.control.forward(), 0);
            world.x = 3.1;
            world.frame();
            assertTrue(world.control.forward() > 0 && world.control.forward() < 1);
            assertNull(outcome(ticket));
            world.x = 3.48;
            world.frame();
            assertEquals(ARRIVED, outcome(ticket));
            assertTrue(world.control.neutral());
            assertSame(AnirufTickDrivers.noOp(), world.tickDriver());
            assertFalse(world.moves.cancel(ticket.getId()));
            int reads = world.reads;
            world.frame();
            assertEquals(reads, world.reads);
            assertEquals(1, plans.get());
        }
    }

    @Test public void shortCircuitsInvalidTargetsAndChecksGroundEvenAtDestination() {
        try (var world = new WalkSession(param -> { throw new AssertionError("Unexpected query"); })) {
            assertEquals(INVALID_TARGET, outcome(world.move(Double.NaN)));
            assertEquals(INVALID_TARGET, outcome(world.moves.move(new MoveParam("elsewhere", START))));
            var arrived = world.move(.5);
            var high = world.moves.move(new MoveParam(WORLD, new Vec3d(.5, 65, .5)));
            var far = world.move(100);
            var airborne = world.move(.5);
            world.frame();
            assertEquals(ARRIVED, outcome(arrived));
            world.frame();
            assertEquals(UNSUPPORTED_TERRAIN, outcome(high));
            world.frame();
            assertEquals(OUT_OF_RANGE, outcome(far));
            world.grounded = false;
            world.frame();
            assertEquals(UNSUPPORTED_TERRAIN, outcome(airborne));
            world.clear();
            assertEquals(UNBOUND, outcome(world.move(.5)));
        }
    }

    @Test public void losingLookOrMovementDoesNotSpendTheStallBudget() {
        try (var world = new WalkSession(p -> frame -> QueryStep.ready(direct(p.getTarget())))) {
            world.yaw = 90;
            var task = world.move(2.5);
            world.frame();
            for (var lane : List.of(ActionLane.LOOK, ActionLane.MOVEMENT)) {
                for (int i = 0; i <= MoveLimits.STALL_FRAMES; i++) {
                    world.actions.submit(new ActionOffer(500, lane, 100, sink -> {}));
                    world.frame();
                    assertTrue(world.control.neutral());
                    assertNull(outcome(task));
                }
                if (lane == ActionLane.LOOK) {
                    assertEquals(0, world.turns);
                    for (int i = 0; i < 4; i++) world.frame();
                }
            }
            world.frame();
            assertTrue(world.control.forward() > 0);
            for (int i = 0; i <= MoveLimits.STALL_FRAMES; i++) world.frame();
            assertEquals(STUCK, outcome(task));
            assertTrue(world.control.neutral());
        }
    }

    @Test public void firstCancelsStalePlanningThenResumesFromANewRun() throws Exception {
        var planned = new ArrayList<Double>();
        var started = new CountDownLatch(1);
        var finished = new CountDownLatch(1);
        var release = new CompletableFuture<Void>();
        try (var world = new WalkSession(param -> {
            planned.add(param.getTarget().x());
            if (planned.size() != 1) return frame -> QueryStep.ready(direct(param.getTarget()));
            return frame -> QueryStep.compute(param.getTarget(), target -> {
                started.countDown();
                release.join(); // Late worker ignores cancellation and returns an obsolete path.
                finished.countDown();
                return direct(target);
            });
        })) {
            var first = world.move(2.5);
            var queued = world.move(3.5);
            world.frame();
            assertTrue(started.await(2, TimeUnit.SECONDS));
            assertEquals(List.of(2.5), planned);
            var urgent = new MoveParam(WORLD, new Vec3d(1.5, 64, .5));
            urgent.setPreempt(true);
            var replacement = world.moves.move(urgent);
            release.complete(null);
            assertTrue(finished.await(2, TimeUnit.SECONDS));
            world.frame();
            assertEquals(List.of(2.5, 1.5), planned);
            assertTrue(world.control.neutral());
            world.x = 1.5;
            world.frame();
            assertEquals(ARRIVED, outcome(replacement));
            assertNull(outcome(first));
            world.frame();
            assertEquals(List.of(2.5, 1.5, 2.5), planned);
            assertTrue(world.moves.cancel(queued.getId()));
            assertEquals(CANCELLED, outcome(queued));
            for (int i = 0; i < 5 && world.control.forward() <= 0; i++) world.frame();
            assertTrue(world.control.forward() > 0);
            assertTrue(world.moves.cancel(first.getId()));
            world.frame();
            assertTrue(world.control.neutral());
            assertEquals(CANCELLED, outcome(first));
            var prefix = "walk task_id=" + first.getId() + " event=";
            var lines = world.diagnostics.stream().filter(line -> line.startsWith(prefix)).toList();
            assertTrue(lines.size() >= 4);
            assertTrue(lines.stream().anyMatch(line -> line.contains("plan attempt=2 run=2")));
            var end = lines.stream().filter(line -> line.contains("event=end outcome=CANCELLED")).findFirst()
                    .orElseThrow();
            assertTrue(end.contains("outcome=CANCELLED target=2.5,64.0,0.5 start=0.5,64.0,0.5"));
            assertTrue(end.contains("replans=0"));
            assertTrue(end.contains("plans=2") || end.contains("plans=3"));
        } finally {
            release.complete(null);
        }
    }

    @Test public void replacementDriverOwnsAllItsFramesAndTheOldPlanIsDiscarded() {
        var plans = new AtomicInteger();
        try (var world = new WalkSession(param -> {
            plans.incrementAndGet();
            return frame -> QueryStep.ready(direct(param.getTarget()));
        })) {
            var customTicks = new AtomicInteger();
            AnirufTickDriver custom = (self, time, sink) -> customTicks.incrementAndGet();
            var ticket = world.move(2.5);
            world.frame();
            var saved = world.tickDriver();
            world.setTickDriver(custom);
            world.frame();
            world.frame();
            assertSame(custom, world.tickDriver());
            assertEquals(2, customTicks.get());
            assertNull(outcome(ticket));
            world.setTickDriver(saved);
            world.frame();
            assertTrue(world.control.neutral());
            assertEquals(2, plans.get());
            world.setTickDriver(custom);
            world.behavior.close();
            assertEquals(CLOSED, outcome(ticket));
            assertEquals(CLOSED, outcome(world.move(1.5)));
            assertSame(custom, world.tickDriver());
        }
    }

    @Test public void rebindAndUnbindCleanUpBeforeCompletingTickets() {
        var slices = new AtomicInteger();
        try (var world = new WalkSession(p -> frame -> {
            slices.incrementAndGet();
            return QueryStep.defer();
        })) {
            var active = world.move(2.5);
            var next = world.move(3.5);
            var submitted = new AtomicReference<MoveTicket>();
            active.getCompletion().thenRun(() -> submitted.set(world.move(.5)));
            world.frame();
            world.bind(world.body);
            world.frame();
            assertEquals(BINDING_CHANGED, outcome(active));
            assertEquals(BINDING_CHANGED, outcome(next));
            assertEquals(ARRIVED, outcome(submitted.get()));
            assertEquals(1, slices.get());
            var last = world.move(1.5);
            world.frame();
            world.clear();
            world.frame();
            assertEquals(UNBOUND, outcome(last));
            assertTrue(world.diagnostics.get(1).startsWith(
                    "walk task_id=" + active.getId() + " event=end outcome=BINDING_CHANGED"));
            assertTrue(world.diagnostics.get(2).contains("target=3.5,64.0,0.5 start=- last_feet=- net_blocks=-"));
            assertTrue(world.diagnostics.get(5).contains("outcome=UNBOUND"));
            assertEquals(2, slices.get());
            assertSame(AnirufTickDrivers.noOp(), world.tickDriver());
        }
    }

    @Test public void distinguishesPlanningFailuresAndStopsWhenDisplaced() {
        for (var status : List.of(SearchStatus.UNREACHABLE, SearchStatus.INSUFFICIENT_DATA, SearchStatus.BUDGET_EXHAUSTED)) {
            try (var world = new WalkSession(p -> frame -> QueryStep.ready(
                    new RouteResult(null, status, 0, Set.of(), null, List.of(), List.of())))) {
                var ticket = world.move(2.5);
                world.frame();
                world.frame();
                assertEquals(MoveOutcome.valueOf(status.name()), outcome(ticket));
                assertTrue(world.control.neutral());
            }
        }
        try (var world = new WalkSession(p -> frame -> QueryStep.ready(direct(p.getTarget())))) {
            var ticket = world.move(2.5);
            world.frame();
            world.z += 2;
            world.frame();
            assertEquals(OFF_ROUTE, outcome(ticket));
            assertTrue(world.control.neutral());
            world.queries.close();
            var failed = world.move(3.5);
            world.frame();
            assertEquals(FAILED, outcome(failed));
            assertTrue(world.control.neutral());
        }
    }

    @Test public void logsOneRouteAndObservedDisplacementWithoutExtraReads() {
        try (var world = new WalkSession(p -> frame -> {
            var sample = new Sampling("private", START, 10L, 11L, 546, 0);
            var line = List.of(new RouteStep(START, p.getTarget(), Movement.WALK));
            return QueryStep.ready(new RouteResult(sample, SearchStatus.REACHED, 12, Set.of(), 4.65, line, line));
        })) {
            var task = world.move(1.6);
            world.frame();
            world.frame();
            assertTrue(world.control.forward() > 0);
            world.x = 1.5;
            world.frame();
            assertEquals(ARRIVED, outcome(task));
            assertEquals(3, world.reads);
            var prefix = "walk task_id=" + task.getId() + " event=";
            assertEquals(List.of(
                    prefix + "plan attempt=1 run=1 target=1.6,64.0,0.5 from=0.5,64.0,0.5",
                    prefix + "route attempt=1 status=REACHED blocked=- cost=4.65 expanded=12 cells=546"
                            + " unknown_cells=0 first_tick=10 sample_span_ticks=2 segments=1 actions=WALK@1.6,64.0,0.5",
                    prefix + "end outcome=ARRIVED target=1.6,64.0,0.5 start=0.5,64.0,0.5 last_feet=1.5,64.0,0.5"
                            + " net_blocks=1.0 observations=3 elapsed_ticks=3 plans=1 replans=0"), world.diagnostics);
        }
    }

    @Test public void distinguishesRejectionMissingObservationAndZeroDisplacement() {
        try (var world = new WalkSession(p -> frame -> QueryStep.ready(new RouteResult(null,
                SearchStatus.UNREACHABLE, 5, Set.of(Obstruction.BLOCK_CLEARANCE), null, List.of(), List.of())))) {
            assertEquals(INVALID_TARGET, outcome(world.moves.move(null)));
            assertEquals("walk task_id=- event=rejected outcome=INVALID_TARGET target=-", world.diagnostics.get(0));
            world.missingBody = true;
            var missing = world.move(2.5);
            world.frame();
            assertEquals(INSUFFICIENT_DATA, outcome(missing));
            assertTrue(world.diagnostics.get(1).contains("start=- last_feet=- net_blocks=- observations=0"));
            world.missingBody = false;
            var task = world.move(2.5);
            world.frame();
            world.frame();
            assertEquals(UNREACHABLE, outcome(task));
            assertTrue(world.control.neutral());
            assertEquals(3, world.reads);
            assertEquals(5, world.diagnostics.size());
            assertTrue(world.diagnostics.get(3).contains("status=UNREACHABLE blocked=BLOCK_CLEARANCE cost=- expanded=5"));
            assertTrue(world.diagnostics.get(3).endsWith("first_tick=- sample_span_ticks=- segments=0 actions=-"));
            assertTrue(world.diagnostics.get(4).contains("outcome=UNREACHABLE"));
            assertTrue(world.diagnostics.get(4).contains("net_blocks=0.0 observations=2 elapsed_ticks=2"));
        }
    }

    @Test public void abbreviatesLongRoutesOnlyInTheLog() {
        var path = new ArrayList<RouteStep>();
        for (int i = 0; i <= MoveLimits.MAX_LOGGED_SEGMENTS; i++) {
            var from = new Vec3d(.5 + i * .5, 64, .5);
            path.add(new RouteStep(from, from.add(new Vec3d(.5, 0, 0)), Movement.WALK));
        }
        var route = new RouteResult(null, SearchStatus.REACHED, 25, Set.of(), 8.5, path, path);
        try (var world = new WalkSession(p -> frame -> QueryStep.ready(route))) {
            var task = world.move(path.get(path.size() - 1).getTo().x());
            world.frame();
            world.frame();
            var line = world.diagnostics.get(1);
            assertTrue(line.contains("segments=" + path.size()));
            assertTrue(line.endsWith(">..."));
            assertEquals(MoveLimits.MAX_LOGGED_SEGMENTS, line.split("WALK@").length - 1);
            for (var step : path) {
                world.x = step.getTo().x();
                world.frame();
            }
            assertEquals(ARRIVED, outcome(task));
            assertEquals(3, world.diagnostics.size());
        }
    }

    @Test public void diagnosticFailureCannotChangeControlOrStrandATicket() {
        try (var world = new WalkSession(p -> frame -> QueryStep.ready(direct(p.getTarget())))) {
            world.log = line -> { throw new IllegalStateException("unavailable log"); };
            var task = world.move(1.5);
            world.frame();
            world.frame();
            assertTrue(world.control.forward() > 0);
            world.x = 1.5;
            world.frame();
            assertEquals(ARRIVED, outcome(task));
            assertTrue(world.control.neutral());
            assertEquals(INVALID_TARGET, outcome(world.moves.move(null)));
            var queued = world.move(3.5);
            assertTrue(world.moves.cancel(queued.getId()));
            assertEquals(CANCELLED, outcome(queued));
        }
    }
}
