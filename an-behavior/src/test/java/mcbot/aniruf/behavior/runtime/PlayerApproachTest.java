package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.runtime.MoveMcpControllerTest.drive;
import static org.junit.Assert.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.enums.MoveStage;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class PlayerApproachTest {
    private final EntityRef player = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);

    private MoveMcpController bound(MoveWorld world) {
        return new MoveMcpController(world.body.moves, Runnable::run).forPlayer(player.uuid());
    }

    private CompletableFuture<WalkResult> follow(MoveWorld world, double x, double y, double z) {
        world.players.put(player, new VecCoords(x, y, z));
        return bound(world).moveTo(null, null, null, null, null, null, null, "sender");
    }

    private WalkResult stop(MoveWorld world, double x, double y, double z) throws Exception {
        var result = follow(world, x, y, z);
        drive(world.body, result);
        assertTrue(world.plans.isEmpty());
        assertFalse(result.join().isStarted());
        assertTrue(world.body.control.neutral());
        return result.join();
    }

    @Test public void loggedHalfBlockStopNeedsNeitherAnExactStandAtThePlayerNorAPlacement() throws Exception {
        try (var world = new MoveWorld()) {
            world.plateau = -100;
            world.rise = 55;
            world.put(0, MoveWorld.STONE, 20);
            var body = world.body;
            body.x = -3.48858;
            body.y = 119;
            body.z = 56.6306;
            var result = stop(world, -3.7, 119.5, 56.8);
            assertTrue(result.isSuccess());
            assertEquals(APPROACHED, result.getOutcome());
            assertEquals(MoveStage.EXECUTION, result.getStage());
            assertNull(result.getStopReason());
            assertEquals(0, result.getActualDisplacement(), 0);
            assertEquals(119, result.getFinalFeet().y(), 0);
            assertSame(AnirufTickDrivers.noOp(), body.tickDriver());
            assertEquals(2, world.playerReads);
            for (int i = 0; i < 4; i++) body.frame();
            assertEquals(2, world.playerReads);
        }
    }

    @Test public void sameLongTripAndHalfBlockTargetRetainExactCoordinateSemantics() throws Exception {
        for (boolean sender : List.of(true, false)) {
            try (var world = new MoveWorld()) {
                world.plateau = -100;
                world.rise = 55;
                var body = world.body;
                body.x = -22.76558;
                body.y = 119;
                body.z = 56.6306;
                world.players.put(player, new VecCoords(-3.7, 119.5, 56.8));
                var trip = sender ? follow(world, -3.7, 119.5, 56.8)
                        : bound(world).moveTo(-3.7, 119.5, 56.8, null, null, null, null, null);
                drive(body, trip);
                var result = trip.join();
                assertTrue(body.diagnostics.toString(), world.plans.size() >= 2);
                assertTrue(result.isStarted());
                assertTrue(result.getActualDisplacement() > 17);
                assertEquals(sender, result.isSuccess());
                assertEquals(body.diagnostics.toString(), sender ? APPROACHED : PARTIAL, result.getOutcome());
                assertEquals(sender ? 2 : 0, world.playerReads);
                assertTrue(Math.hypot(body.x + 3.7, body.z - 56.8) <= 1.5);
                assertNull(result.getSelectedTarget());
                if (!sender) assertEquals(119.5, result.getOriginalTarget().y(), 0);
            }
        }
    }

    @Test public void boundariesUseExactGeometryEvenWhenTheRoundedSnapshotLooksCloseEnough() throws Exception {
        for (double y : List.of(63., 65.)) {
            try (var world = new MoveWorld()) {
                assertEquals(APPROACHED, stop(world, 2, y, .5).getOutcome());
            }
        }
        for (var point : List.of(new VecCoords(2.001, 64, .5), new VecCoords(.5, 65.001, .5),
                new VecCoords(.5, 62.999, .5), new VecCoords(1.6, 64, 1.6))) {
            try (var world = new MoveWorld(request -> frame -> QueryStep.defer())) {
                var trip = follow(world, point.x(), point.y(), point.z());
                world.body.frame();
                world.body.frame();
                assertFalse(trip.isDone());
                assertEquals(1, world.plans.size());
                trip.cancel(false);
            }
        }
    }

    @Test public void collisionBetweenBodiesBlocksButADiagonalSideCornerDoesNot() throws Exception {
        try (var world = new MoveWorld()) {
            world.edits.put(new Coords(1, 64, 0), MoveWorld.STONE);
            assertEquals("BLOCK_CLEARANCE", stop(world, 2, 64, .5).getStopReason());
            assertEquals("BLOCK_CLEARANCE", stop(world, 1.65, 64, 1.34).getStopReason());
            assertEquals(APPROACHED, stop(world, 1.5, 64, 1.5).getOutcome());
        }
    }

    @Test public void noSuccessOnUnknownDangerousUnsupportedOrUnsettledGround() throws Exception {
        try (var world = new MoveWorld()) {
            world.unknownColumns.add(0);
            assertEquals("UNKNOWN_TERRAIN", stop(world, 1.5, 64, .5).getStopReason());
            world.unknownColumns.clear();
            var under = new Coords(0, 63, 0);
            world.edits.put(under, "minecraft:magma_block");
            assertEquals("HAZARD", stop(world, 1.5, 64, .5).getStopReason());
            world.edits.remove(under);
            world.gaps.add(0);
            assertEquals("NO_SUPPORT", stop(world, 1.5, 64, .5).getStopReason());
            world.gaps.clear();
            world.body.grounded = false;
            assertEquals("NO_SUPPORT", stop(world, 1.5, 64, .5).getStopReason());
            world.body.grounded = true;
            world.body.vx = .1;
            world.body.x = 1.4;
            var moving = follow(world, 1.5, 64, .5);
            world.body.frame();
            assertTrue(moving.isDone());
            assertEquals(APPROACHED, moving.join().getOutcome());
            world.body.vx = 0;
            world.playerAlive = false;
            var trip = follow(world, 1.5, 64, .5);
            world.body.frame();
            assertTrue(trip.isDone());
            assertEquals(REFERENCE_INVALID, trip.join().getOutcome());
        }
    }

    @Test public void stalePlayerCannotBeReplacedByAnotherPlayerOrByTheFrozenPosition() throws Exception {
        try (var world = new MoveWorld()) {
            world.body.x = 5;
            var leave = follow(world, 1.5, 64, .5);
            for (int i = 0; i < 8 && !leave.isDone(); i++) {
                world.body.frame();
                world.body.travel();
            }
            assertFalse(leave.isDone());
            var point = world.players.remove(player);
            world.players.put(new EntityRef(player.uuid(), "test:other"), point);
            world.players.put(new EntityRef(UUID.randomUUID(), WalkSession.WORLD), point);
            world.body.frame();
            assertTrue(leave.isDone());
            assertEquals(REFERENCE_INVALID, leave.join().getOutcome());
            world.body.x = .5;
            var departed = follow(world, 6.5, 64, .5);
            world.body.frame();
            world.players.put(player, new VecCoords(30, 64, .5));
            drive(world.body, departed);
            assertFalse(departed.join().isSuccess());
        }
    }

    @Test public void aPlayerWhoComesCloserCanEndAnOutstandingSearch() throws Exception {
        try (var world = new MoveWorld(request -> frame -> QueryStep.defer())) {
            var trip = follow(world, 20, 64, .5);
            world.body.frame();
            world.players.put(player, new VecCoords(1.5, 64, .5));
            drive(world.body, trip);
            assertEquals(APPROACHED, trip.join().getOutcome());
            assertFalse(trip.join().isStarted());
            assertEquals(1, world.plans.size());
        }
    }

    @Test public void senderRequiresTheHostIdentityAndExcludesOtherArguments() {
        try (var world = new MoveWorld()) {
            var direct = new MoveMcpController(world.body.moves, Runnable::run);
            world.players.put(player, new VecCoords(1.5, 64, .5));
            for (var caller : List.of(direct, direct.forPlayer(world.body.body.uuid()))) {
                assertEquals(REFERENCE_INVALID, caller.moveTo(null, null, null, null, null, null, null, "sender")
                        .join().getOutcome());
            }
            var move = bound(world);
            assertEquals(INVALID_TARGET, move.moveTo(null, null, null, null, 2., null, null, "sender").join().getOutcome());
            assertEquals(INVALID_TARGET, move.moveTo(1.5, 64., .5, null, null, null, null, "sender").join().getOutcome());
            assertTrue(world.plans.isEmpty());
            assertEquals(0, world.playerReads);
        }
    }
}
