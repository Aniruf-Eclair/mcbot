package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.WalkDirection.FORWARD;
import static mcbot.aniruf.behavior.runtime.MoveWorld.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.common.domain.Coords;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.console.ConsoleMcpWiring;
import org.junit.Test;

public class PublicConstructionTest {
    private static void lowGap(MoveWorld world, int x) {
        world.gaps.add(x);
        for (int z = -16; z <= 16; z++) world.edits.put(new Coords(x, 66, z), STONE);
    }

    private static int drive(MoveWorld world, CompletableFuture<?> done) throws Exception {
        var body = world.body;
        int placements = 0;
        while (!done.isDone() && body.time < 650) {
            body.frame();
            if (!body.uses.isEmpty()) {
                placements++;
                world.commitUse();
            }
            assertFalse(body.jumpPulse);
            body.travel();
            if (body.control.neutral()) Thread.sleep(1);
        }
        assertTrue(body.diagnostics.toString(), done.isDone());
        return placements;
    }

    @Test public void mcpDirectionRecountsTheHotbarAfterBuildingOnAnEarlierLeg() throws Exception {
        for (int stock : List.of(1, 64)) try (var world = new MoveWorld()) {
            lowGap(world, 1);
            lowGap(world, 18);
            world.put(8, STONE, stock);
            world.put(3, DIRT, 1);
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var registry = ConsoleMcpWiring.worldRegistry(null, getClass().getClassLoader(),
                    type -> type == MoveMcpController.class ? move : null);
            var result = (CompletableFuture<?>) registry.invokeGuarded(registry.find("move_to"),
                    ModJson.parseObject("{\"direction\":\"forward\",\"distance\":24}"));
            int placements = drive(world, result);
            assertEquals(world.body.diagnostics.toString(), 2, placements);
            assertEquals(world.body.diagnostics.toString(), ARRIVED, ((WalkResult) result.join()).getOutcome());
            assertEquals(List.of(Math.min(64, stock + 1), stock),
                    world.plans.stream().map(request -> request.getPolicy().getBlockBudget()).toList());
            assertEquals(stock - 1, world.stock.getOccupiedSlots().stream().mapToInt(s -> s.getStack().getCount()).sum());
            assertEquals(DIRT, world.edits.get(new Coords(1, 63, 0)));
            assertEquals(STONE, world.edits.get(new Coords(18, 63, 0)));
        }
    }

    @Test public void lostBankStockCancellationAndRebindingBeforePlacementDoNotSpendBlocks() throws Exception {
        for (String change : List.of("bank", "stock", "cancel", "binding", "unknown")) {
            try (var world = new MoveWorld()) {
                lowGap(world, 1);
                world.put(0, DIRT, 2);
                var body = world.body;
                var move = new MoveMcpController(body.moves, Runnable::run);
                var result = move.moveTo(4.5, 64., .5, null, null, null, null, null);
                while (!body.control.sneak() && !result.isDone() && body.time < 200) {
                    body.frame();
                    body.travel();
                    if (body.control.neutral()) Thread.sleep(1);
                }
                assertTrue(body.diagnostics.toString(), body.control.sneak());
                assertTrue(body.uses.isEmpty());
                switch (change) {
                    case "bank" -> world.gaps.add(2);
                    case "stock" -> world.put(0, DIRT, 0);
                    case "cancel" -> assertTrue(result.cancel(false));
                    case "binding" -> body.bind(body.body);
                    case "unknown" -> world.unknownColumns.add(1);
                }
                for (int i = 0; i < 15; i++) {
                    body.frame();
                    body.travel();
                    assertTrue(body.uses.isEmpty());
                }
                assertTrue(change, result.isDone());
                if (!result.isCancelled()) assertFalse(result.join().isSuccess());
                assertFalse(world.edits.containsKey(new Coords(1, 63, 0)));
            }
        }
    }

    @Test public void insufficientSecondLegStockReportsOnlyTheGroundActuallyReached() throws Exception {
        try (var world = new MoveWorld()) {
            lowGap(world, 1);
            lowGap(world, 18);
            world.put(0, STONE, 1);
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var result = move.moveTo(24.5, 64., .5, null, null, null, null, null);
            assertEquals(1, drive(world, result));
            assertEquals(world.body.diagnostics.toString(), PARTIAL, result.join().getOutcome());
            assertFalse(result.join().isSuccess());
            assertEquals(24.5, result.join().getOriginalTarget().x(), 0);
            assertTrue(result.join().getFinalFeet().x() > 16 && result.join().getFinalFeet().x() < 18);
            assertFalse(world.edits.containsKey(new Coords(18, 63, 0)));
        }
    }

    @Test public void luaCoordinatesBuildARealPillarAndJumpOntoTheVerifiedLedge() throws Exception {
        try (var world = new MoveWorld()) {
            world.plateau = 1;
            world.rise = 2;
            world.put(2, DIRT, 1);
            var body = world.body;
            var registry = MoveLuaControllerTest.registry(new MoveMcpController(body.moves, Runnable::run));
            var result = (CompletableFuture<?>) registry.callLuaTool("move_to",
                    ModJson.parseObject("{\"x\":1.5,\"y\":66,\"z\":0.5}"));
            while (!result.isDone() && body.time < 250) {
                body.frame();
                if (!body.uses.isEmpty()) {
                    assertTrue(body.y > 65 && !body.grounded);
                    world.commitUse();
                }
                body.travel();
                if (body.control.neutral()) Thread.sleep(1);
                if (body.jumpPulse) {
                    body.vy = .42;
                    body.grounded = false;
                }
                if (!body.grounded) {
                    body.y += body.vy;
                    body.vy = (body.vy - .08) * .98;
                    double floor = body.x >= .7 ? 66 : world.edits.isEmpty() ? 64 : 65;
                    if (body.vy < 0 && body.y <= floor) {
                        body.y = floor;
                        body.vy = 0;
                        body.grounded = true;
                    }
                }
            }
            assertTrue(body.diagnostics.toString(), result.isDone());
            assertEquals(body.diagnostics.toString(), ARRIVED, ((WalkResult) result.join()).getOutcome());
            assertEquals(2, body.jumps);
            assertEquals(DIRT, world.edits.get(new Coords(0, 64, 0)));
            assertTrue(world.stock.getOccupiedSlots().isEmpty());
        }
    }

    @Test public void referenceAndDirectedExplorationCanBuildWithinTheirSelectionBudgets() throws Exception {
        for (boolean exploring : List.of(true, false)) {
            try (var world = new MoveWorld()) {
                lowGap(world, 1);
                world.put(0, STONE, 3);
                var move = new MoveMcpController(world.body.moves, Runnable::run);
                world.edits.put(new Coords(5, 64, 0), "minecraft:oak_log");
                String id = exploring ? null : MoveGoalTest.observe(world, null).getLandmarks().get(0).getReferenceId();
                var result = exploring ? move.moveTo(null, null, null, true, 4., FORWARD, null, null)
                        : move.moveTo(null, null, null, null, 2., null, null, id);
                int placements = drive(world, result);
                assertEquals(world.body.diagnostics.toString(), ARRIVED, result.join().getOutcome());
                assertEquals(1, placements);
                assertEquals(exploring ? 2.5 : 3.5, world.body.x, .15);
                assertEquals(2, world.stock.getOccupiedSlots().get(0).getStack().getCount());
            }
        }
    }

    @Test public void unavailableInvalidOrUnknownSuppliesNeverProduceAPlacement() throws Exception {
        for (String problem : List.of("empty", "tagged", "backpack", "rare", "unloaded")) {
            try (var world = new MoveWorld()) {
                lowGap(world, 1);
                switch (problem) {
                    case "tagged" -> {
                        world.put(0, STONE, 4);
                        world.stock.getOccupiedSlots().get(0).getStack().setTagged(true);
                    }
                    case "backpack" -> world.put(9, STONE, 4);
                    case "rare" -> world.put(0, "minecraft:diamond_block", 4);
                    case "unloaded" -> {
                        world.put(0, STONE, 4);
                        world.unknownColumns.add(1);
                    }
                }
                var move = new MoveMcpController(world.body.moves, Runnable::run);
                var result = move.moveTo(4.5, 64., .5, null, null, null, null, null);
                assertEquals(0, drive(world, result));
                assertFalse(problem, result.join().isSuccess());
                assertFalse(problem, result.join().isStarted());
                assertEquals(.5, world.body.x, 0);
            }
        }
    }

    @Test public void placementCannotSucceedWithoutTheBlockAndTheMatchingDebit() throws Exception {
        for (boolean fake : List.of(true, false)) {
            try (var world = new MoveWorld()) {
                lowGap(world, 1);
                world.put(1, DIRT, 1);
                var body = world.body;
                var move = new MoveMcpController(body.moves, Runnable::run);
                var result = move.moveTo(4.5, 64., .5, null, null, null, null, null);
                while (body.time < 200 && !result.isDone() && body.uses.isEmpty()) {
                    body.frame();
                    body.travel();
                    if (body.control.neutral()) Thread.sleep(1);
                }
                assertEquals(body.diagnostics.toString(), 1, body.uses.size());
                if (fake) world.edits.put(new Coords(1, 63, 0), DIRT);
                body.frame();
                assertTrue(result.isDone());
                assertEquals(PLACEMENT_FAILED, result.join().getOutcome());
                assertTrue(body.uses.isEmpty());
                assertTrue(body.x < 1.3);
            }
        }
    }
}
