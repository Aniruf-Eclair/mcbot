package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.MOVE_TIMEOUT_TICKS;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.MoveStage.*;
import static org.junit.Assert.*;

import java.util.ArrayDeque;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.behavior.move.MoveBehavior;
import mcbot.aniruf.behavior.move.domain.MoveAccess;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.behavior.runtime.BehaviorRuntime;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.wire.ModJson;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.platform.console.ConsoleMcpWiring;
import org.junit.Test;

public class MoveMcpControllerTest {
    @Test public void onlyMoveToExposesVerifiedRelayProgressAndRebindingStillEndsTheWait() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var result = (McpTool.ResultFuture<WalkResult>) move.moveTo(80.5, 64., .5, null, null, null, null, null);
            assertEquals(QueryLimits.TIMEOUT.toMillis() + MOVE_TIMEOUT_TICKS * 50L, result.additionalWaitMs);
            assertEquals(0, result.progress.getAsLong());
            while (body.time < 300 && !result.isDone() && result.progress.getAsLong() == 0) {
                body.frame();
                body.travel();
                if (body.control.neutral()) Thread.sleep(1);
            }
            assertFalse(result.isDone());
            assertEquals(body.time, result.progress.getAsLong());
            body.bind(body.body);
            body.frame();
            assertTrue(result.isDone());
            assertEquals(BINDING_CHANGED, result.join().getOutcome());
            var walk = (McpTool.ResultFuture<WalkResult>) move.walk(0, 1);
            assertEquals(result.additionalWaitMs, walk.additionalWaitMs);
            assertNull(walk.progress);
            drive(body, walk);
            assertEquals(COMPLETED, walk.join().getOutcome());
        }
    }

    @Test public void attachesOnlyTheSuccessfulCompletionsOwnBindingAndObservationClock() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            body.time = 12000; // Deliberately different from the runtime's own frame counter.
            var self = body.bound().orElseThrow();
            var move = new MoveMcpController(body.moves, Runnable::run);
            var exact = move.moveTo(.5, 64., .5, null, null, null, null, null);
            drive(body, exact);
            assertEquals(ARRIVED, exact.join().getOutcome());
            assertContext(exact.join(), self, (long) body.time);
            var feet = new Vec3d(.5, 64, .5);
            var plain = new WalkResult(true, ARRIVED, EXECUTION, false, feet, feet,
                    0., null, null, null, null, null, null);
            assertEquals(plain, exact.join());
            assertEquals(plain.hashCode(), exact.join().hashCode());
            assertEquals(plain.toString(), exact.join().toString());
            assertEquals(ModJson.toTree(plain), ModJson.toTree(exact.join()));

            var walk = move.walk(0, 1);
            drive(body, walk);
            assertEquals(COMPLETED, walk.join().getOutcome());
            long completed = body.time;
            var stale = move.walk(0, 1);
            body.bind(body.body);
            body.frame();
            assertNotSame(self, body.bound().orElseThrow());
            assertContext(walk.join(), self, completed);
            assertEquals(BINDING_CHANGED, stale.join().getOutcome());
            assertContext(stale.join(), null, null);
            assertContext(move.walk(0, -1).join(), null, null);
        }
    }

    @Test public void rebindingTheSameEntityAtCompletionDoesNotTransferTheObservation() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var old = body.bound().orElseThrow();
            body.log = line -> {
                if (line.contains("event=end")) body.bind(body.body);
            };
            var move = new MoveMcpController(body.moves, Runnable::run);
            var exact = move.moveTo(.5, 64., .5, null, null, null, null, null);
            drive(body, exact);
            assertEquals(ARRIVED, exact.join().getOutcome());
            assertNotSame(old, body.bound().orElseThrow());
            assertContext(exact.join(), null, null);
        }
    }

    @Test public void missingObservationClockLeavesTheOriginalSuccessIntact() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            for (var clock : new LongSupplier[] {null, () -> -1, () -> { throw new IllegalStateException(); }}) {
                var defer = (mcbot.aniruf.query.AnirufQuery<mcbot.aniruf.navigation.route.domain.RouteParam,
                        mcbot.aniruf.navigation.route.domain.RouteResult>) (param -> frame -> QueryStep.defer());
                var behavior = new BehaviorRuntime(body, body.actions);
                var moves = new MoveBehavior(behavior, body, body.queries, defer, defer,
                        new MoveAccess(world, world, world, world, world), body.references, clock, body.log::accept);
                try (behavior) {
                    var move = new MoveMcpController(moves, Runnable::run);
                    var exact = move.moveTo(.5, 64., .5, null, null, null, null, null);
                    for (int i = 0; i < 3 && !exact.isDone(); i++) {
                        body.time++;
                        behavior.beforeTick();
                        body.tick();
                    }
                    assertTrue(exact.isDone());
                    assertEquals(ARRIVED, exact.join().getOutcome());
                    assertContext(exact.join(), null, null);
                }
            }
        }
    }

    private static void assertContext(WalkResult result, AnirufRef binding, Long tick) throws Exception {
        var owner = WalkResult.class.getDeclaredField("binding");
        var time = WalkResult.class.getDeclaredField("sampleTick");
        for (var field : Set.of(owner, time)) {
            assertEquals(Set.of(MethodTag.SELF), Set.of(field.getAnnotation(InfoEntity.class).value()));
            field.setAccessible(true);
        }
        assertEquals(Set.of(ParamTag.SUBJECT, ParamTag.REFERENCE), Set.of(owner.getAnnotation(InfoParam.class).value()));
        assertEquals(Set.of(ParamTag.SAMPLE_TICK, ParamTag.CURRENT), Set.of(time.getAnnotation(InfoParam.class).value()));
        assertEquals(InfoUnit.TICK, time.getAnnotation(InfoParam.class).unit());
        assertSame(binding, owner.get(result));
        assertEquals(tick, time.get(result));
    }

    @Test public void registersOnlyTheNewToolsAndSerializesMeasuredReceipts() throws Exception {
        try (var world = new MoveWorld()) {
            world.put(0, MoveWorld.STONE, 20);
            var body = world.body;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var registry = ConsoleMcpWiring.worldRegistry(null, getClass().getClassLoader(),
                    type -> type == MoveMcpController.class ? move : null);
            assertSkill(registry, "move_to");
            assertSkill(registry, "walk");
            var entry = registry.find("move_to");
            assertNull(registry.find("walk_to"));
            assertNull(registry.find("walk_relative"));
            assertNotNull(registry.find("walk"));
            assertEquals(ToolGuard.COMPANION, entry.meta().guard());
            assertEquals(ToolThread.TICK, entry.meta().thread());
            var tool = registry.worldDefinitions().get("move_to");
            assertEquals(Group.ACTION, tool.getContributionGroup());
            var input = ModJson.toTree(tool.getInputSchema()).getAsJsonObject();
            assertEquals(Set.of("x", "y", "z", "explore", "radius", "direction", "distance", "reference_id"),
                    input.getAsJsonObject("properties").keySet());
            assertTrue(!input.has("required") || input.getAsJsonArray("required").isEmpty());
            assertEquals(ModJson.parseObject("{\"enum\":[\"forward\",\"backward\",\"left\",\"right\"]}").get("enum"),
                    input.getAsJsonObject("properties").getAsJsonObject("direction").get("enum"));
            assertFalse(input.get("additionalProperties").getAsBoolean());
            assertFalse(input.getAsJsonObject("properties").getAsJsonObject("distance").has("maximum"));
            var walkEntry = registry.find("walk");
            var walkSchema = ModJson.toTree(registry.worldDefinitions().get("walk").getInputSchema()).getAsJsonObject();
            assertEquals(Set.of("angle", "distance"), walkSchema.getAsJsonObject("properties").keySet());
            assertEquals(2, walkSchema.getAsJsonArray("required").size());

            for (String invalid : Set.of("{}", "{\"x\":10.5,\"z\":0.5}",
                    "{\"x\":2,\"y\":64,\"z\":0.5,\"explore\":true}",
                    "{\"explore\":false}", "{\"explore\":true,\"reference_id\":\"obs_invalid\"}",
                    "{\"reference_id\":\"obs_invalid\",\"direction\":\"forward\"}")) {
                var reply = (CompletableFuture<?>) registry.invokeGuarded(entry, ModJson.parseObject(invalid));
                assertEquals(INVALID_TARGET, ((WalkResult) reply.join()).getOutcome());
                var rejected = ModJson.toTree(reply.join()).getAsJsonObject();
                assertFalse(rejected.has("origin"));
                assertFalse(rejected.has("final_feet"));
                assertFalse(rejected.has("selected_target"));
                assertFalse(rejected.has("previous_target"));
                assertFalse(rejected.has("horizontal_contact"));
            }
            assertThrows(McpException.class, () -> registry.invokeGuarded(walkEntry, ModJson.parseObject("{\"angle\":30}")));
            assertThrows(McpException.class, () -> registry.invokeGuarded(entry,
                    ModJson.parseObject("{\"explore\":true,\"direction\":\"sideways\"}")));

            var unknown = (CompletableFuture<?>) registry.invokeGuarded(entry,
                    ModJson.parseObject("{\"reference_id\":\"obs_unknown\"}"));
            body.frame();
            assertEquals("UNKNOWN_REFERENCE", ((WalkResult) unknown.join()).getStopReason());

            var instant = (CompletableFuture<?>) registry.invokeGuarded(entry,
                    ModJson.parseObject("{\"x\":0.5,\"y\":64,\"z\":0.5}"));
            body.horizontalCollision = true;
            body.frame();
            body.frame();
            assertEquals(ModJson.parseObject("{\"success\":true,\"outcome\":\"ARRIVED\",\"stage\":\"EXECUTION\","
                    + "\"started\":false,\"actual_displacement\":0,\"origin\":{\"x\":0.5,\"y\":64,\"z\":0.5},"
                    + "\"final_feet\":{\"x\":0.5,\"y\":64,\"z\":0.5}}"), ModJson.toTree(instant.join()));
            body.horizontalCollision = null;

            var request = ModJson.parseObject("{\"x\":10.25,\"y\":64,\"z\":0.5}");
            var reply = (McpTool.ResultFuture<?>) registry.invokeGuarded(entry, request);
            assertTrue(reply.additionalWaitMs > 0);
            assertFalse(reply.isDone());
            drive(body, reply);
            assertEquals(10.25, body.x, .16);
            assertEquals(new RoutePolicy(2, 20, 0., 0.), world.plans.get(0).getPolicy());
            assertEquals(20, world.stock.getOccupiedSlots().get(0).getStack().getCount());
            var receipt = ModJson.toTree(reply.join()).getAsJsonObject();
            assertEquals(Set.of("success", "outcome", "stage", "started", "origin", "final_feet",
                    "actual_displacement"), receipt.keySet());
            assertTrue(receipt.get("success").getAsBoolean());
            assertEquals("ARRIVED", receipt.get("outcome").getAsString());
            assertEquals("EXECUTION", receipt.get("stage").getAsString());
            assertTrue(receipt.get("started").getAsBoolean());
            assertEquals(9.75, receipt.get("actual_displacement").getAsDouble(), .25);
            assertEquals(ModJson.toTree(new Vec3d(.5, 64, .5)), receipt.get("origin"));
            assertEquals(body.x, receipt.getAsJsonObject("final_feet").get("x").getAsDouble(), .15);

            var direct = (CompletableFuture<?>) registry.invokeGuarded(walkEntry,
                    ModJson.parseObject("{\"angle\":37,\"distance\":1}"));
            drive(body, direct);
            var walked = ModJson.toTree(direct.join()).getAsJsonObject();
            assertEquals(Set.of("success", "outcome", "stage", "started", "origin", "final_feet", "actual_displacement",
                    "requested_distance", "forward_progress"), walked.keySet());
            assertEquals("COMPLETED", walked.get("outcome").getAsString());
            assertEquals(1, walked.get("requested_distance").getAsDouble(), 0);
            assertEquals(1, walked.get("forward_progress").getAsDouble(), .081);
        }
    }

    @Test public void distinguishesApproachingAnObstructedGoalFromAnInvalidStart() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var alreadyThere = move.moveTo(.5, 64., .5, null, null, null, null, null);
            body.frame();
            body.frame();
            var feet = new Vec3d(.5, 64, .5);
            assertEquals(new WalkResult(true, ARRIVED, EXECUTION, false, feet, feet,
                    0., null, null, null, null, null, null), alreadyThere.join());
            assertTrue(world.plans.isEmpty());

            body.horizontalCollision = true;
            world.edits.put(new Coords(2, 64, 0), MoveWorld.STONE);
            var goal = move.moveTo(2.25, 64., .5, null, null, null, null, null);
            drive(body, goal);
            var approached = goal.join();
            assertTrue(approached.getOutcome() == PARTIAL || approached.getOutcome() == OFF_ROUTE
                    || approached.getOutcome() == BLOCKED);
            assertEquals(GOAL, approached.getStage());
            assertTrue(approached.getStopReason() != null);
            assertTrue(approached.isStarted());
            assertEquals(1., approached.getActualDisplacement(), .2);
            assertEquals(feet, approached.getOrigin());
            assertTrue(approached.getFinalFeet().x() + .3 < 2);
            assertNull(approached.getSelectedTarget());
            assertEquals(Boolean.TRUE, approached.getHorizontalContact());

            body.x = .5;
            body.vx = 0;
            world.edits.put(new Coords(0, 64, 0), MoveWorld.STONE);
            var start = move.moveTo(4.5, 64., .5, null, null, null, null, null);
            drive(body, start);
            assertEquals(UNREACHABLE, start.join().getOutcome());
            assertEquals(START, start.join().getStage());
            assertEquals("COLLISION", start.join().getStopReason());
            assertFalse(start.join().isStarted());
            assertNull(start.join().getHorizontalContact());
            assertEquals(.5, body.x, 0);
        }
    }

    @Test public void projectsHorizontalContactAfterARouteSegmentWinsAndIssuesThrust() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var reply = move.moveTo(3.5, 64., .5, null, null, null, null, null);
            for (int i = 0; i < 150 && !reply.isDone() && body.x == .5; i++) {
                body.frame();
                body.travel();
                if (body.control.neutral()) Thread.sleep(1);
            }
            assertTrue(body.x > .5);
            body.horizontalCollision = true;
            body.frame();
            body.travel();
            body.horizontalCollision = false;
            drive(body, reply);
            var receipt = ModJson.toTree(reply.join()).getAsJsonObject();
            assertTrue(receipt.get("horizontal_contact").getAsBoolean());
            assertEquals("ARRIVED", receipt.get("outcome").getAsString());
            assertFalse(receipt.has("stop_reason"));
        }
    }

    @Test public void confirmsExactArrivalWithoutASettleWait() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            body.roundVelocity = true;
            body.x = .60;
            body.vx = .04;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var completion = move.moveTo(.5, 64., .5, null, null, null, null, null);
            body.frame();
            body.travel();
            drive(body, completion);
            assertEquals(completion.join().toString(), ARRIVED, completion.join().getOutcome());
            assertEquals(.5, body.x, .2);
        }
    }

    @Test public void cancellingTheReplyStopsOnlyItsTicketOnTheServerThread() throws Exception {
        try (var world = new MoveWorld(p -> frame -> QueryStep.defer())) {
            var body = world.body;
            var server = new ArrayDeque<Runnable>();
            var move = new MoveMcpController(body.moves, server::add);
            var first = move.moveTo(5.5, 64., .5, null, null, null, null, null);
            body.frame();
            var next = move.moveTo(.5, 64., .5, null, null, null, null, null);
            body.frame();
            assertFalse(next.isDone());
            assertTrue(CompletableFuture.supplyAsync(() -> first.cancel(false)).get());
            assertNotSame(AnirufTickDrivers.noOp(), body.tickDriver());
            server.remove().run();
            body.frame();
            body.frame();
            assertTrue(first.isCancelled());
            assertTrue(next.isDone());
            assertEquals(ARRIVED, next.join().getOutcome());
            assertFalse(next.cancel(false));
            assertTrue(server.isEmpty());
            assertSame(AnirufTickDrivers.noOp(), body.tickDriver());
        }
    }

    private static void assertSkill(McpToolRegistry registry, String name) {
        ToolDefinition definition = registry.worldDefinitions().get(name);
        assertNotNull(definition.getSkill());
        var meta = registry.find(name).schema().getAsJsonObject("_meta");
        assertEquals(definition.getSkill(), meta.get("mcbot/skill").getAsString());
        String summary = definition.getSkill().lines().filter(line -> !line.isBlank()).findFirst().orElseThrow().strip();
        assertEquals(summary, definition.getDescription());
    }

    static void drive(WalkSession body, CompletableFuture<?> result) throws Exception {
        for (int tick = 0; tick < 500 && !result.isDone(); tick++) {
            body.frame();
            assertTrue(body.uses.isEmpty());
            body.travel();
            if (body.control.neutral()) Thread.sleep(1);
        }
        assertTrue("Expected a completed movement result", result.isDone());
    }
}
