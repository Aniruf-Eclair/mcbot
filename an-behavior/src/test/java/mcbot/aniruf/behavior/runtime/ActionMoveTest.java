package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.runtime.MoveWorld.*;
import static mcbot.aniruf.behavior.runtime.WalkSession.WORLD;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.behavior.move.domain.MoveTicket;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.traversal.enums.Movement;
import org.junit.Test;

public class ActionMoveTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);
    private static final Vec3d BANK = new Vec3d(3.5, 64, .5);
    private static final Vec3d END = new Vec3d(6.5, 64, .5);

    private static MoveParam move(Vec3d to, int count) {
        var param = new MoveParam(WORLD, to);
        param.setPolicy(new RoutePolicy(2, count, 3., 1.));
        param.setAllowedBlocks(List.of(DIRT, STONE));
        return param;
    }

    private static MoveWorld route(RouteStep... path) {
        var result = new RouteResult(null, SearchStatus.REACHED, 1, Set.of(), 1., List.of(path), List.of(path));
        return new MoveWorld(param -> frame -> QueryStep.ready(result));
    }

    private static MoveOutcome outcome(MoveTicket ticket) {
        var future = ticket.getCompletion().toCompletableFuture();
        return future.isDone() ? future.join().getOutcome() : null;
    }

    private static void contest(WalkSession body, ActionLane lane) {
        body.actions.submit(new ActionOffer(500, lane, 100, sink -> {}));
        body.frame();
        assertTrue(body.control.neutral());
        assertFalse(body.jumpPulse);
        assertTrue(body.uses.isEmpty());
    }

    @Test public void realPlannerBuildsTwoThenJumpsAndRunsThroughTheLanding() throws Exception {
        try (var world = new MoveWorld()) {
            world.gaps.addAll(List.of(1, 2, 3, 4));
            world.put(3, DIRT, 2);
            var body = world.body;
            var ticket = body.moves.move(move(new Vec3d(8.5, 64, .5), 2));
            int air = 0;
            boolean sprint = false, crossed = false, moving = false;
            for (int i = 0; i < 600 && outcome(ticket) == null; i++) {
                body.frame();
                if (!body.uses.isEmpty()) world.commitUse();
                if (body.jumpPulse) {
                    assertTrue(sprint);
                    assertEquals(2, world.edits.size());
                    assertTrue(body.control.sprint());
                    body.vx += .2;
                    body.vy = .42;
                    air = 12;
                }
                sprint = body.control.sprint();
                if (air > 0) {
                    assertTrue(body.control.sprint());
                    body.vx += body.control.forward() * (air == 12 ? .1274 : .0255);
                    body.x += body.vx;
                    body.vx *= air == 12 ? .546 : .91;
                    body.y += body.vy;
                    body.vy = (body.vy - .08) * .98;
                    body.grounded = --air == 0;
                    if (body.grounded) {
                        assertTrue(body.x >= 5);
                        body.y = 64;
                        body.vy = 0;
                    }
                } else {
                    if (!crossed && body.jumps == 1) {
                        assertEquals(1, body.control.forward(), 0);
                        assertEquals(-90, body.yaw, .01);
                        crossed = true;
                    }
                    moving |= body.control.forward() != 0;
                    if (!moving) Thread.sleep(1);
                    body.travel();
                    for (int x = 1; x <= 4; x++) {
                        if (body.x >= x + .8) assertTrue(crossed || world.edits.containsKey(new Coords(x, 63, 0)));
                    }
                }
            }
            assertEquals(ARRIVED, outcome(ticket));
            assertEquals(1, world.plans.size());
            assertEquals(1, body.jumps);
            assertTrue(crossed);
            assertEquals(Set.of(new Coords(1, 63, 0), new Coords(2, 63, 0)), world.edits.keySet());
            assertTrue(world.stock.getOccupiedSlots().isEmpty());
        }
    }

    @Test public void jumpAndSprintRequireFreshCoupledGrantsAndAnObservedLanding() {
        try (var world = route(new RouteStep(START, BANK, PARKOUR), new RouteStep(BANK, END, WALK))) {
            var body = world.body;
            var ticket = body.moves.move(move(END, 0));
            body.frame();
            for (var lane : List.of(ActionLane.LOOK, ActionLane.MOVEMENT, ActionLane.JUMP)) {
                body.frame();
                assertTrue(body.control.sprint());
                assertFalse(body.jumpPulse);
                contest(body, lane);
            }
            body.frame();
            assertFalse(body.jumpPulse);
            body.frame();
            assertTrue(body.jumpPulse);
            body.grounded = false;
            body.x = BANK.x();
            body.frame();
            assertNull(outcome(ticket));
            body.x += .6;
            body.vx = .2;
            body.grounded = true;
            body.frame();
            assertEquals(1, body.control.forward(), 0);
            assertEquals(-90, body.yaw, .001);
            body.x = END.x();
            body.frame();
            assertNull(outcome(ticket));
            body.vx = 0;
            body.frame();
            assertEquals(ARRIVED, outcome(ticket));
        }
    }

    @Test public void shortJumpCutsThrustAndNeverSkipsAReceivingCorner() {
        var bank = new Vec3d(2.5, 64, .5);
        var corner = new Vec3d(2.5, 64, 3.5);
        try (var world = route(new RouteStep(START, bank, PARKOUR), new RouteStep(bank, corner, WALK))) {
            var body = world.body;
            body.moves.move(move(corner, 0));
            body.frame();
            body.frame();
            body.frame();
            assertTrue(body.jumpPulse);
            body.grounded = false;
            for (int i = 0; i < 5; i++) body.frame();
            assertEquals(0, body.control.forward(), 0);
            body.x = bank.x() + .6;
            body.grounded = true;
            for (int i = 0; i < 5; i++) body.frame();
            assertTrue(body.control.forward() > 0);
            assertEquals(180, Math.abs(Math.IEEEremainder(body.yaw + 90, 360)), .001);
        }
    }

    @Test public void pillarWaitsForFeetToClearThenSkipsRecenteringBeforeTheLedge() {
        var top = new Vec3d(.5, 65, .5);
        var ledge = new Vec3d(1.5, 66, .5);
        try (var world = route(new RouteStep(START, top, PILLAR), new RouteStep(top, ledge, JUMP))) {
            world.plateau = 1;
            world.rise = 2;
            world.put(2, DIRT, 1);
            var body = world.body;
            var ticket = body.moves.move(move(ledge, 1));
            body.frame();
            body.frame();
            assertTrue(body.jumpPulse);
            body.grounded = false;
            body.y = 65;
            body.frame();
            assertTrue(body.uses.isEmpty());
            body.y = 65.1;
            contest(body, ActionLane.INTERACT);
            body.frame();
            world.commitUse();
            assertEquals(Set.of(new Coords(0, 64, 0)), world.edits.keySet());
            body.frame();
            assertTrue(body.uses.isEmpty());
            assertNull(outcome(ticket));
            body.x += .19;
            body.grounded = true;
            body.y = 65;
            for (int i = 0; i < 6 && body.jumps < 2; i++) {
                body.frame();
                if (!body.jumpPulse) assertEquals(0, body.control.forward(), 0);
            }
            assertEquals(2, body.jumps);
            assertEquals(-90, body.yaw, .001);
            body.grounded = false;
            body.y = 66.2;
            body.frame();
            body.grounded = true;
            body.y = 66;
            body.x = ledge.x();
            body.frame();
            assertEquals(ARRIVED, outcome(ticket));
        }
    }

    @Test public void hotbarOnlyAndBudgetSurvivesInterruptionAndCallerMutation() {
        var dest = new Vec3d(1.5, 64, .5);
        try (var world = route(new RouteStep(START, dest, BRIDGE))) {
            world.gaps.add(1);
            world.put(0, STONE, 1);
            world.put(1, DIRT, 2);
            world.put(2, "minecraft:gold_block", 20);
            world.put(3, DIRT, 20);
            world.stock.getOccupiedSlots().get(3).getStack().setTagged(true);
            world.put(9, STONE, 20);
            var body = world.body;
            var order = new ArrayList<>(List.of(DIRT, STONE));
            var param = move(dest, 1);
            param.setAllowedBlocks(order);
            var ticket = body.moves.move(param);
            order.clear();
            body.frame();
            body.frame();
            assertTrue(body.control.sneak());
            assertEquals(.31, body.control.forward(), .001);
            body.x = 1.1;
            contest(body, ActionLane.INTERACT);
            body.frame();
            var placement = body.uses.get(0).getUse().getPlacement();
            assertEquals(DIRT, placement.getItemId());
            assertEquals(1, placement.getHotbarIndex().intValue());
            world.commitUse();
            var urgent = new MoveParam(WORLD, new Vec3d(body.x, body.y, body.z));
            urgent.setPreempt(true);
            var first = body.moves.move(urgent);
            body.frame();
            assertEquals(ARRIVED, outcome(first));
            body.frame();
            assertEquals(2, world.plans.size());
            assertEquals(0, world.plans.get(1).getPolicy().getBlockBudget().intValue());
            body.frame();
            assertEquals(UNSUPPORTED_TERRAIN, outcome(ticket));
            assertTrue(body.uses.isEmpty());
        }
    }

    @Test public void rejectedOrWrongPlacementNeverCrossesOrRetries() {
        for (int response = 0; response < 3; response++) {
            var dest = new Vec3d(1.5, 64, .5);
            try (var world = route(new RouteStep(START, dest, BRIDGE))) {
                world.gaps.add(1);
                world.put(3, DIRT, 2);
                var body = world.body;
                var ticket = body.moves.move(move(dest, 2));
                body.frame();
                body.x = 1.1;
                body.frame();
                assertEquals(1, body.uses.size());
                if (response == 1) world.edits.put(new Coords(1, 63, 0), DIRT); // no matching debit
                if (response == 2) {
                    world.commitUse();
                    world.edits.put(new Coords(1, 63, 0), STONE);
                }
                body.frame();
                assertEquals(PLACEMENT_FAILED, outcome(ticket));
                assertTrue(body.control.neutral());
                assertTrue(body.uses.isEmpty());
                assertEquals(1, world.plans.size());
            }
        }
    }

    @Test public void earlyLandingOnLaunchBankNeverTurnsIntoAWalkOverTheGap() {
        try (var world = route(new RouteStep(START, BANK, PARKOUR))) {
            world.gaps.addAll(List.of(1, 2));
            var body = world.body;
            body.moves.move(move(BANK, 0));
            body.frame();
            body.frame();
            body.frame();
            assertTrue(body.jumpPulse);
            body.grounded = false;
            body.y += .4;
            body.frame();
            body.grounded = true;
            body.y = 64;
            body.x += .2;
            body.frame();
            assertTrue(body.control.neutral());
            body.frame();
            assertTrue(body.control.neutral());
            assertEquals(2, world.plans.size());
        }
    }

    @Test public void bridgeDoesNotSpendAfterAnObstructionAppearsOrStockDisappears() {
        var dest = new Vec3d(1.5, 64, .5);
        for (boolean obstruction : List.of(false, true)) {
            try (var world = route(new RouteStep(START, dest, BRIDGE))) {
                world.gaps.add(1);
                world.put(1, DIRT, 1);
                var body = world.body;
                body.moves.move(move(dest, 1));
                body.frame();
                body.frame();
                assertTrue(body.control.sneak());
                body.x = 1.1;
                if (obstruction) world.edits.put(new Coords(1, 65, 0), STONE);
                else world.put(1, "minecraft:diamond_block", 1);
                body.frame();
                assertTrue(body.uses.isEmpty());
                assertTrue(body.control.neutral());
            }
        }
    }

    @Test public void staleRunwayReplansOnceAndNeverLaunches() {
        try (var world = route(new RouteStep(START, BANK, PARKOUR))) {
            var body = world.body;
            var ticket = body.moves.move(move(BANK, 0));
            body.frame();
            body.frame();
            assertTrue(body.control.sprint());
            world.gaps.add(4);
            for (int i = 0; i < 8; i++) {
                body.frame();
                assertTrue(body.control.neutral());
            }
            assertEquals(0, body.jumps);
            assertEquals(2, world.plans.size());
            assertEquals(OFF_ROUTE, outcome(ticket));
            assertEquals(6, body.diagnostics.size());
            assertTrue(body.diagnostics.get(1).contains("actions=PARKOUR@3.5,64.0,0.5"));
            assertTrue(body.diagnostics.get(2).contains("event=replan attempt=1 reason=OFF_ROUTE segment=0"));
            assertTrue(body.diagnostics.get(5).endsWith("plans=2 replans=1"));
        }
    }

    @Test public void enforcesLegalSuppliesAndForwardsBoundsAndCosts() {
        try (var world = new MoveWorld(param -> frame -> QueryStep.defer())) {
            world.put(0, DIRT, 2);
            world.put(1, "minecraft:diamond_block", 30);
            world.put(2, STONE, 4);
            world.stock.getOccupiedSlots().get(2).getStack().setTagged(true);
            world.put(9, STONE, 12);
            var body = world.body;
            var far = new Vec3d(16.5, 67, .5);
            var param = move(far, 64);
            var ticket = body.moves.move(param);
            body.frame();
            var plan = world.plans.get(0);
            assertEquals(16, plan.getBounds().getRadius().intValue());
            assertEquals(3, plan.getBounds().getVerticalRadius().intValue());
            assertEquals(3, plan.getBounds().getMaxDrop().intValue());
            assertEquals(new RoutePolicy(2, 2, 3., 1.), plan.getPolicy());
            assertTrue(body.moves.cancel(ticket.getId()));
            param.setAllowedBlocks(List.of());
            ticket = body.moves.move(param);
            body.frame();
            assertEquals(0, world.plans.get(1).getPolicy().getBlockBudget().intValue());
            assertTrue(body.moves.cancel(ticket.getId()));
            param.setAllowedBlocks(List.of("minecraft:diamond_block"));
            assertEquals(INVALID_POLICY, outcome(body.moves.move(param)));
            param.setAllowedBlocks(List.of(DIRT));
            param.setPolicy(new RoutePolicy(3, 1, 0., 0.));
            assertEquals(INVALID_POLICY, outcome(body.moves.move(param)));
        }
    }

    @Test public void stepsAndDropsRequireObservedGroundAtTargetHeight() {
        for (Movement mode : List.of(STEP_UP, STEP_DOWN, DROP)) {
            double height = mode == STEP_UP ? .5 : mode == STEP_DOWN ? -.5 : -3;
            var goal = new Vec3d(1.5, 64 + height, .5);
            try (var world = route(new RouteStep(START, goal, mode))) {
                world.plateau = 1;
                world.rise = height;
                var body = world.body;
                var ticket = body.moves.move(move(goal, 0));
                body.frame();
                body.frame();
                assertTrue(body.control.forward() > 0);
                assertFalse(body.jumpPulse);
                body.x = goal.x();
                if (height < 0) {
                    body.grounded = false;
                    body.frame();
                    assertNull(outcome(ticket));
                }
                body.grounded = true;
                body.y = goal.y();
                body.frame();
                assertEquals(ARRIVED, outcome(ticket));
            }
        }
    }
}
