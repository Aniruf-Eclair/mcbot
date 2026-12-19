package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.MAX_OBSTACLE_WAIT_FRAMES;
import static mcbot.aniruf.behavior.move.constant.MoveLimits.MOVE_TIMEOUT_TICKS;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.MoveStage.GOAL;
import static mcbot.aniruf.behavior.move.enums.WalkDirection.FORWARD;
import static mcbot.aniruf.navigation.traversal.enums.Movement.WALK;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.behavior.move.domain.MoveResult;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Vec3d;
import mcbot.mcp.wire.ModJson;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import org.junit.Test;

public class MoveRecoveryTest {
    @Test public void routesAroundNewMissingGroundToTheOriginalFeet() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            hole(world, 2, 0);
            reachObstruction(body, completion);
            assertTrue(world.plans.size() >= 1);
            MoveMcpControllerTest.drive(body, completion);
            assertEquals(body.diagnostics.toString(), ARRIVED, completion.join().getOutcome());
            assertNull(completion.join().getStopReason());
            assertTrue(world.plans.size() >= 2);
            var lastPlan = world.plans.get(world.plans.size() - 1);
            assertEquals(world.plans.get(0).getTarget(), lastPlan.getTarget());
            assertFalse(world.plans.get(0).getBounds().isRequireWalkEnvelope());
            assertTrue(lastPlan.getBounds().isRequireWalkEnvelope());
            var blocked = body.diagnostics.stream().filter(line -> line.contains("event=blocked ")).toList();
            assertTrue(body.diagnostics.toString(), blocked.size() >= 1);
            var prediction = blocked.get(0);
            assertTrue(prediction, prediction.contains("reason=NO_SUPPORT segment=0 feet="));
            assertTrue(prediction, prediction.contains("step=WALK@0.5,64.0,0.5>5.5,64.0,0.5"));
            assertTrue(prediction, prediction.contains(" coast_end=") && prediction.contains(" input_end=")
                    && prediction.contains(" predicted_end=") && prediction.contains(" gap_at=2.0,64.0,0.5 failed_end="));
            assertTrue(body.diagnostics.stream().anyMatch(line -> line.contains("event=replan ")
                    && line.contains("obstruction=NO_SUPPORT consecutive_replans=1")));
            assertEquals(5.5, body.x, .2);
            assertEquals(.5, body.z, .2);
        }
    }

    @Test public void aSecondLossOfSupportCanUseANewPlanAfterAdvancing() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            hole(world, 2, 0);
            while (body.time < 200 && !completion.isDone()
                    && body.diagnostics.stream().noneMatch(line -> line.contains("event=route attempt=2 "))) {
                body.frame();
                body.travel();
                if (body.control.neutral()) Thread.sleep(1);
            }
            assertFalse(body.diagnostics.toString(), completion.isDone());
            assertTrue(world.plans.size() >= 2);
            world.gaps.add(4);
            GapMoveTest.cross(world, completion, 5.5);
            assertEquals(body.diagnostics.toString(), ARRIVED, completion.join().getOutcome());
            assertTrue(world.plans.size() >= 3);
            assertEquals(world.plans.get(0).getTarget(), world.plans.get(2).getTarget());
        }
    }

    @Test public void twoConsecutiveReplansExhaustTheBudgetEvenWhenEachSearchReturnsAPath() {
        try (var world = staleRoute()) {
            world.body.x = .875;
            world.gaps.add(1);
            var done = exact(world.body, 8.5);
            finishBlocked(world, done, 3);
            assertFalse(done.join().isStarted());
            assertTrue(world.body.diagnostics.stream().anyMatch(line ->
                    line.contains("event=replan ") && line.contains("consecutive_replans=2")));
            assertTrue(world.body.diagnostics.stream().anyMatch(line ->
                    line.contains("event=end outcome=BLOCKED") && line.contains("stop_reason=NO_SUPPORT")));
        }
    }

    @Test public void onlyOneFullBlockCloserToTheOriginalGoalRestoresBothRetries() {
        for (double advance : List.of(0.999, 1.0)) {
            try (var world = staleRoute()) {
                world.body.x = .875;
                world.gaps.add(1);
                var done = exact(world.body, 8.5);
                resumeAndBlockAt(world, 2, .875 + advance);
                finishBlocked(world, done, advance == 1 ? 4 : 3);
                assertTrue(done.join().isStarted());
            }
        }
    }

    @Test public void retreatingAndRecoveringTheSameBlockCannotEarnMoreReplans() {
        try (var world = staleRoute()) {
            world.body.x = 1.875;
            world.gaps.add(2);
            var done = exact(world.body, 8.5);
            resumeAndBlockAt(world, 2, .875);
            resumeAndBlockAt(world, 3, 1.875);
            finishBlocked(world, done, 3);
        }
    }

    // Return the same stale path so the real execution sweep, not search failure, bounds retries.
    private static MoveWorld staleRoute() {
        return new MoveWorld(param -> {
            var path = List.of(new RouteStep(new Vec3d(.5, 64, .5), param.getTarget(), WALK));
            return frame -> QueryStep.ready(new RouteResult(null, SearchStatus.REACHED, 1, Set.of(), 8., path, path));
        });
    }

    private static void resumeAndBlockAt(MoveWorld world, int plan, double x) {
        var body = world.body;
        while (body.time < 60 && world.plans.size() < plan) body.frame();
        assertTrue(body.diagnostics.toString(), world.plans.size() >= plan);
        world.gaps.clear();
        body.frame();
        assertTrue(body.control.worldMagnitude() > 0);
        double from = body.x;
        for (int i = 1; i <= 8; i++) {
            body.x = from + (x - from) * i / 8;
            body.frame();
        }
        world.gaps.add((int) Math.ceil(x));
    }

    private static void finishBlocked(MoveWorld world, CompletableFuture<MoveResult> done, int expectedPlans) {
        var body = world.body;
        while (!done.isDone() && body.time < 100) body.frame();
        assertTrue(body.diagnostics.toString(), done.isDone());
        assertEquals(BLOCKED, done.join().getOutcome());
        assertEquals("NO_SUPPORT", done.join().getStopReason());
        assertTrue(body.diagnostics.toString(), world.plans.size() >= expectedPlans);
    }

    @Test public void anEarlierStepDownCanStillReachTheLowDestination() throws Exception {
        try (var world = new MoveWorld()) {
            world.plateau = 4;
            world.rise = -1;
            var body = world.body;
            var request = new MoveToParam(5.5, 63., .5, null, null, null, null, null);
            var done = body.moves.moveTo(request).getCompletion().toCompletableFuture();
            startMoving(body, done);
            world.plateau = 2;
            while (body.time < 300 && !done.isDone()) {
                body.frame();
                body.travel();
                if (body.control.neutral()) Thread.sleep(1);
                if (body.x >= 2.3 && body.y > 63) {
                    body.vy = (body.vy - .08) * .98;
                    body.y = Math.max(63, body.y + body.vy);
                    body.grounded = body.y == 63;
                }
            }
            assertTrue(body.diagnostics.toString(), done.isDone());
            assertEquals(body.diagnostics.toString(), ARRIVED, done.join().getOutcome());
            assertTrue(body.diagnostics.stream().anyMatch(s -> s.contains("event=route attempt=2 ") && s.contains("DROP@")));
            assertTrue(world.plans.size() >= 2);
            assertEquals(0, body.jumps);
            assertEquals(63, body.y, 0);
        }
    }

    @Test public void unknownAndHazardousGroundDoNotAuthorizeARecovery() throws Exception {
        for (String reason : List.of("UNKNOWN_TERRAIN", "HAZARD")) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                var result = exact(body, 5.5);
                startMoving(body, result);
                if (reason.equals("UNKNOWN_TERRAIN")) world.unknownColumns.add(2);
                else world.edits.put(new Coords(2, 63, 0), "minecraft:magma_block");
                MoveMcpControllerTest.drive(body, result);
                assertEquals(body.diagnostics.toString(), BLOCKED, result.join().getOutcome());
                assertEquals(reason, result.join().getStopReason());
                assertTrue(world.plans.size() >= 1);
                assertTrue(body.x < 2);
            }
        }
    }

    @Test public void aDiagonalWithAMissingSideCornerNeedsNoRecovery() throws Exception {
        try (var world = new MoveWorld()) {
            hole(world, 2, 1);
            var body = world.body;
            var request = new MoveToParam(3.5, 64., 3.5, null, null, null, null, null);
            var completion = body.moves.moveTo(request).getCompletion().toCompletableFuture();
            MoveMcpControllerTest.drive(body, completion);
            assertEquals(body.diagnostics.toString(), ARRIVED, completion.join().getOutcome());
            assertTrue(body.diagnostics.toString(), body.diagnostics.stream().anyMatch(line -> line.endsWith("plans=1 replans=0")));
            assertEquals(3.5, body.x, .15);
            assertEquals(3.5, body.z, .15);
        }
    }

    @Test public void negativeDiagonalCanCrossTheSupportedSideOfAnOffsetCorner() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            body.x = -13.684;
            body.y = 115;
            body.z = 82.727;
            // Synthetic L-shaped floor at the logged coordinates. The centre crosses z=83 before x=-14.
            world.edits.put(new Coords(-14, 114, 82), MoveWorld.STONE);
            world.edits.put(new Coords(-14, 114, 83), MoveWorld.STONE);
            world.edits.put(new Coords(-15, 114, 83), MoveWorld.STONE);
            var request = new MoveToParam(-14.5, 115., 83.5, null, null, null, null, null);
            var done = body.moves.moveTo(request).getCompletion().toCompletableFuture();
            MoveMcpControllerTest.drive(body, done);
            assertEquals(body.diagnostics.toString(), ARRIVED, done.join().getOutcome());
            assertTrue(world.plans.size() >= 1);
            assertEquals(0, body.jumps);
            assertTrue(body.diagnostics.stream().noneMatch(line -> line.contains("event=blocked ")));
        }
    }

    @Test public void aGapOnDriftThrustOrCombinedTravelBrakesBeforeTheFirstPush() {
        var start = new Vec3d(.85, 64, .85);
        var goal = new Vec3d(.85, 64, 3.5);
        var path = List.of(new RouteStep(start, goal, WALK));
        for (var missing : List.of(new Coords(1, 63, 0), new Coords(0, 63, 1), new Coords(1, 63, 1))) {
            try (var world = new MoveWorld(param -> frame -> QueryStep.ready(
                    new RouteResult(null, SearchStatus.REACHED, 1, Set.of(), 1., path, path)))) {
                var body = world.body;
                body.x = body.z = .85;
                body.vx = missing.z() == 0 ? .07 : .12;
                world.edits.put(missing, "minecraft:air");
                var ticket = body.moves.moveTo(new MoveToParam(goal.x(), goal.y(), goal.z(),
                        null, null, null, null, null));
                body.frame();
                body.frame();
                assertTrue(world.plans.size() >= 1);
                assertEquals(missing.toString(), 0, body.control.worldMagnitude(), 0);
                assertTrue(body.moves.cancel(ticket.getId()));
                assertFalse(ticket.getCompletion().toCompletableFuture().join().isStarted());
            }
        }
    }

    @Test public void jumpsANewGapAfterBrakingAndReplanningOnce() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            world.gaps.add(2);
            reachObstruction(body, completion);
            GapMoveTest.cross(world, completion, 5.5);
            assertEquals(ARRIVED, completion.join().getOutcome());
            assertTrue(world.plans.size() >= 2);
            assertTrue(world.plans.get(1).getBounds().isRequireWalkEnvelope());
        }
    }

    @Test public void missingGroundAcrossTheWholeRouteStopsAfterOneSearchRetry() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            world.gaps.addAll(List.of(2, 3, 4));
            MoveMcpControllerTest.drive(body, completion);
            var outcome = completion.join().getOutcome();
            assertTrue(body.diagnostics.toString(), outcome == PARTIAL || outcome == OFF_ROUTE);
            assertEquals("UNREACHABLE", completion.join().getStopReason());
            assertTrue(world.plans.size() >= 2);
            assertTrue(body.x < 2);
            assertEquals(0, body.jumps);
        }
    }

    @Test public void lostFootingOrDestroyedExactDestinationCannotTriggerAnotherRoute() throws Exception {
        for (boolean destination : List.of(true, false)) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                var completion = exact(body, 5.5);
                startMoving(body, completion);
                if (destination) world.gaps.add(5);
                else world.gaps.addAll(List.of(0, 1));
                MoveMcpControllerTest.drive(body, completion);
                assertEquals(completion.join().toString(), BLOCKED, completion.join().getOutcome());
                assertEquals("NO_SUPPORT", completion.join().getStopReason());
                if (destination) assertEquals(GOAL, completion.join().getStage());
                assertTrue(world.plans.size() >= 1);
            }
        }
    }

    @Test public void destroyedRelayCanBeBypassedWithoutReplacingTheTripDestination() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 24.5);
            startMoving(body, completion);
            var relay = world.plans.get(0).getSelection().getAnchor().getAnchor();
            hole(world, (int) relay.x(), (int) relay.z());
            MoveMcpControllerTest.drive(body, completion);
            assertEquals(body.diagnostics.toString(), ARRIVED, completion.join().getOutcome());
            assertEquals(24.5, body.x, .15);
            assertEquals(.5, body.z, .15);
            assertTrue(world.plans.size() >= 2);
            assertEquals(new Vec3d(24.5, 64, .5), world.plans.get(1).getTarget());
        }
    }

    private static void hole(MoveWorld world, int x, int z) {
        for (int y = 60; y < 64; y++) world.edits.put(new Coords(x, y, z), "minecraft:air");
    }

    @Test public void resumesTheSameRouteWhenTheObstacleClears() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            wall(world, 2, 0, true);
            reachObstruction(body, completion);
            wall(world, 2, 0, false);
            MoveMcpControllerTest.drive(body, completion);
            assertEquals(completion.join().toString(), ARRIVED, completion.join().getOutcome());
            assertTrue(world.plans.size() >= 1);
            assertEquals(5.5, body.x, .15);
        }
    }

    @Test public void replansAroundAPersistentObstacleForTheOriginalExactGoal() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            wall(world, 2, 0, true);
            reachObstruction(body, completion);
            assertTrue(world.plans.size() >= 1);
            MoveMcpControllerTest.drive(body, completion);
            assertEquals(completion.join().toString(), ARRIVED, completion.join().getOutcome());
            assertTrue(world.plans.size() >= 2);
            assertEquals(world.plans.get(0).getTarget(), world.plans.get(1).getTarget());
            assertNull(completion.join().getPreviousTarget());
            assertTrue(body.diagnostics.stream().anyMatch(line -> line.contains("event=replan ")));
            assertEquals(5.5, body.x, .2);
            assertEquals(.5, body.z, .2);
        }
    }

    @Test public void anImpassableNewWallStopsAfterTheFirstUnreachableSearch() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            for (int z = -12; z <= 12; z++) wall(world, 2, z, true);
            reachObstruction(body, completion);
            MoveMcpControllerTest.drive(body, completion);
            assertEquals(completion.join().toString(), PARTIAL, completion.join().getOutcome());
            assertEquals("UNREACHABLE", completion.join().getStopReason());
            assertTrue(world.plans.size() >= 2);
            assertTrue(body.x + .3 < 2);
            assertTrue(body.diagnostics.stream().anyMatch(line ->
                    line.contains("event=replan ") && line.contains("consecutive_replans=")));
        }
    }

    @Test public void anOccupiedExactDestinationIsNotReplacedOrRetried() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 4.25);
            startMoving(body, completion);
            wall(world, 4, 0, true);
            MoveMcpControllerTest.drive(body, completion);
            var result = completion.join();
            assertEquals(result.toString(), BLOCKED, result.getOutcome());
            assertEquals(GOAL, result.getStage());
            assertEquals("BLOCK_CLEARANCE", result.getStopReason());
            assertTrue(world.plans.size() >= 1);
            assertNull(result.getSelectedTarget());
            assertTrue(body.x + .3 < 4);
        }
    }

    @Test public void retriesExplorationWithTheOriginalWorldDirectionAndBounds() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var completion = move.moveTo(null, null, null, true, 4., FORWARD, null, null);
            startMoving(body, completion);
            wall(world, 2, 0, true);
            body.yaw = 90;
            MoveMcpControllerTest.drive(body, completion);
            assertEquals(completion.join().toString(), ARRIVED, completion.join().getOutcome());
            assertTrue(world.plans.size() >= 2);
            var original = world.plans.get(0).getSelection();
            var retry = world.plans.get(1).getSelection();
            assertEquals(new Vec3d(.5, 64, .5), retry.getFrozenOrigin());
            assertEquals(original, retry);
            var result = completion.join();
            var target = result.getSelectedTarget().subtract(retry.getFrozenOrigin());
            assertTrue(target.x() > 0 && Math.abs(target.z()) <= target.x());
            assertTrue(target.length() <= 4);
            var receipt = ModJson.toTree(result).getAsJsonObject();
            assertEquals(ModJson.toTree(new Vec3d(2.5, 64, .5)), receipt.get("previous_target"));
            assertEquals(ModJson.toTree(result.getSelectedTarget()), receipt.get("selected_target"));
            assertNotEquals(receipt.get("previous_target"), receipt.get("selected_target"));
        }
    }

    @Test public void lostSlotsAndPreemptionDoNotAdvanceRecoveryWhileBlocked() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            wall(world, 2, 0, true);
            reachObstruction(body, completion);
            for (int i = 0; i < MAX_OBSTACLE_WAIT_FRAMES + 5; i++) {
                body.actions.submit(new ActionOffer(500, ActionLane.MOVEMENT, 100, sink -> {}));
                body.frame();
                body.travel();
                assertFalse(completion.isDone());
            }
            assertTrue(world.plans.size() >= 1);

            var urgent = new MoveParam(WalkSession.WORLD, new Vec3d(body.x, 64, body.z));
            urgent.setPreempt(true);
            var preempt = body.moves.move(urgent).getCompletion().toCompletableFuture();
            body.frame();
            body.travel();
            assertEquals(ARRIVED, preempt.join().getOutcome());
            assertFalse(completion.isDone());
            wall(world, 2, 0, false);
            MoveMcpControllerTest.drive(body, completion);
            assertTrue(completion.join().getOutcome() == ARRIVED || completion.join().getOutcome() == INTERRUPTED);
            assertTrue(world.plans.size() >= 1);
        }
    }

    @Test public void aYieldedMoveKeepsItsDeadlineAndReportsTimeoutWithoutACollision() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            body.setTickDriver((self, time, sink) -> {});
            while (body.time < MOVE_TIMEOUT_TICKS) body.frame();
            var result = completion.join();
            assertEquals(result.toString(), INTERRUPTED, result.getOutcome());
            assertEquals("TIMEOUT", result.getStopReason());
            assertTrue(world.plans.size() >= 1);
        }
    }

    @Test public void yieldingDuringTheRecoveryQueryCannotLaunchAnotherReplan() throws Exception {
        var queries = new AtomicInteger();
        try (var world = new MoveWorld(param -> {
            if (queries.incrementAndGet() > 1) return frame -> QueryStep.defer();
            var steps = List.of(new RouteStep(new Vec3d(.5, 64, .5), param.getTarget(), WALK));
            return frame -> QueryStep.ready(new RouteResult(null, SearchStatus.REACHED, 0, Set.of(), 5., steps, steps));
        })) {
            var body = world.body;
            var completion = exact(body, 5.5);
            startMoving(body, completion);
            wall(world, 2, 0, true);
            reachObstruction(body, completion);
            for (int i = 0; i < 30 && queries.get() < 2; i++) {
                body.frame();
                body.travel();
            }
            assertEquals(2, queries.get());
            var saved = body.tickDriver();
            body.setTickDriver((self, time, sink) -> {});
            body.frame();
            assertFalse(completion.isDone());
            body.setTickDriver(saved);
            MoveMcpControllerTest.drive(body, completion);
            assertTrue(completion.join().getOutcome() == INTERRUPTED || completion.join().getOutcome() == ARRIVED);
            assertEquals(2, queries.get());
        }
    }

    private static CompletableFuture<MoveResult> exact(WalkSession body, double x) {
        return body.moves.moveTo(new MoveToParam(x, 64., .5, null, null, null, null, null))
                .getCompletion().toCompletableFuture();
    }

    private static void startMoving(WalkSession body, CompletableFuture<?> completion) throws Exception {
        for (int i = 0; i < 200 && body.x < .8 && !completion.isDone(); i++) {
            body.frame();
            body.travel();
            if (body.control.neutral()) Thread.sleep(1);
        }
        assertTrue(body.diagnostics.toString(), body.x >= .8);
        assertFalse(completion.isDone());
    }

    private static void reachObstruction(WalkSession body, CompletableFuture<MoveResult> completion) {
        for (int i = 0; i < 80; i++) {
            body.frame();
            body.travel();
            assertFalse(completion.isDone());
            assertTrue(body.x + .3 < 2);
            if (body.diagnostics.stream().anyMatch(line -> line.contains("event=blocked "))) return;
        }
        fail("Expected obstruction before reaching the new obstacle");
    }

    private static void wall(MoveWorld world, int x, int z, boolean present) {
        for (int y = 64; y <= 65; y++) {
            var point = new Coords(x, y, z);
            if (present) world.edits.put(point, MoveWorld.STONE);
            else world.edits.remove(point);
        }
    }
}
