package mcbot.forge.aniruf;

import static mcbot.aniruf.navigation.enums.SearchStatus.COMPLETE;
import static mcbot.aniruf.navigation.enums.SearchStatus.REACHED;
import static mcbot.platform.api.world.terrain.enums.TerrainStatus.LOADED;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;
import mcbot.aniruf.posture.domain.PostureParam;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.session.AnirufSessionPulseEnrichment;
import mcbot.aniruf.behavior.look.LookBehavior;
import mcbot.aniruf.behavior.move.MoveBehavior;
import mcbot.aniruf.behavior.move.domain.MoveAccess;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.behavior.runtime.BehaviorRuntime;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.forge.entity.vision.SurveyScene;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.wire.ModJson;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.navigation.constant.NavigationLimits;
import mcbot.aniruf.navigation.explore.domain.ExploreParam;
import mcbot.aniruf.navigation.reachable.domain.ReachableParam;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.aniruf.perception.environment.domain.EnvironmentParam;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.survey.constant.SurveyLimits;
import mcbot.aniruf.perception.survey.enums.LandmarkKind;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarParam;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarResult;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookResult;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.server.ServerIdleWindow;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.collision.domain.CollisionShapeParam;
import mcbot.platform.api.world.collision.domain.CollisionShapeResult;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import mcbot.platform.api.world.terrain.WorldTerrainRead;
import mcbot.platform.api.world.terrain.TerrainRevision;
import mcbot.platform.api.world.terrain.domain.TerrainCell;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import mcbot.platform.api.world.terrain.domain.TerrainQueryResult;
import mcbot.platform.api.world.terrain.domain.WorldBounds;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import mcbot.platform.console.ConsoleMcpWiring;
import org.junit.After;
import org.junit.Test;

/** Real queue and feature wiring, with a flat 7x7 search area and a one-column halo. */
public class ForgeAnirufQueriesTest implements EntityDetailRead, WorldTerrainRead, WorldCollisionRead {
    private static final NavigationBounds BOUNDS = new NavigationBounds(3, 2, 2, 128);
    private static final RouteParam ROUTE = new RouteParam(BOUNDS, new Vec3d(2.5, 64, .5));
    private final Thread server = Thread.currentThread();
    private final PlayerRead players = new PlayerRead() {
        @Override public boolean online(PlayerRef player) { return false; }
        @Override public EntitySnapshot read(PlayerRef player) { throw new AssertionError(); }
    };
    private AnirufRef bound = new AnirufRef(new EntityRef(new UUID(1, 2), "test"));
    private final ForgeAnirufQueries queries = new ForgeAnirufQueries(() -> Optional.ofNullable(bound),
            self -> { throw new AssertionError(); }, this::body, this, vision -> sight(),
            world -> new WorldEntitiesQueryResult(List.of()), this::block, this, this,
            ray -> new RaycastResult(RaycastHitKind.MISS, ray.getFrom(), 0, Optional.empty(), Optional.empty()));

    private long tick;
    private double x = .5, z = .5, vx, vz;
    private float yaw, pitch = -10;
    private int geometryReads;
    private final Set<Coords> cells = new HashSet<>();
    private final Set<Coords> shapes = new HashSet<>();
    private final List<Integer> readsPerTick = new ArrayList<>();
    private boolean tracked;
    private int revision;

    @After public void close() {
        queries.getQueue().close();
    }

    private int idle(int shapeLimit) {
        cells.clear();
        shapes.clear();
        queries.getQueue().onIdle(new ServerIdleWindow() {
            @Override public long tick() { return tick; }
            @Override public boolean hasTime() { return shapes.size() < shapeLimit; }
        });
        assertTrue(cells.size() <= NavigationLimits.IDLE_COLUMNS * 13);
        return cells.size();
    }

    @Test public void serverWiringWarmsBeforeCommandsAndCutsLiveReadsWithoutChangingTheRoute() {
        tracked = true;
        var queue = queries.getQueue();
        var bounds = new NavigationBounds(16, 3, 3, 8192);
        var request = new RouteParam(bounds, new Vec3d(.5, 64, 11.5));
        var cold = queue.submit(queries.getRoute(), request);
        int coldReads = 0;
        while (!cold.isDone() && tick < 10) {
            tickQueryQueue();
            assertTrue(cells.size() <= 12 * 13);
            coldReads += cells.size();
        }
        assertTrue(cold.isDone());
        assertEquals(42 * 13, coldReads);
        assertEquals(REACHED, cold.join().getStatus());
        bound = new AnirufRef(bound.entity());
        int total = 0;
        for (int i = 0; i < 42; i++) {
            tickQueryQueue();
            assertTrue(cells.isEmpty());
            total += idle(Integer.MAX_VALUE);
            assertEquals(cells, shapes);
            if (i == 0) {
                assertTrue(cells.contains(new Coords(0, 64, 12)));
                assertFalse(cells.contains(new Coords(0, 64, -12)));
            }
            if (i >= 26) assertTrue("stationary sweep repeated", cells.isEmpty());
        }
        assertEquals(35 * 35 * 13, total);
        tick += 5000;
        var hot = queue.submit(queries.getRoute(), request);
        tickQueryQueue();
        assertTrue(hot.isDone());
        assertEquals(cold.join().getSteps(), hot.join().getSteps());
        assertEquals(cold.join().getCost(), hot.join().getCost());
        assertEquals(tick, hot.join().getSampling().getFirstTick().longValue());
        assertEquals(tick, hot.join().getSampling().getLastTick().longValue());
        assertEquals(coldReads, hot.join().getSampling().getCells().intValue());
        assertTrue(cells.isEmpty());
        assertTrue(shapes.isEmpty());
        System.out.printf("Forward route: cold=%d hot=%d terrain cells and shapes each, prewarmed=%d%n",
                coldReads, cells.size(), total);

        revision++;
        var dirty = queue.submit(queries.getRoute(), request);
        tickQueryQueue();
        assertFalse(dirty.isDone());
        assertEquals(12 * 13, cells.size());
        dirty.cancel(false);
        bound = new AnirufRef(new EntityRef(bound.uuid(), "elsewhere"));
        tickQueryQueue();
        assertEquals(48 * 13, idle(Integer.MAX_VALUE));
        queue.close();
        assertEquals(0, idle(Integer.MAX_VALUE));
    }

    @Test public void interruptedColumnIsNeverCachedAndMotionLeadsTheView() {
        tracked = true;
        vx = .2;
        tickQueryQueue();
        assertEquals(13, idle(4));
        assertEquals(4, shapes.size());
        var first = Set.copyOf(cells);
        tickQueryQueue();
        assertEquals(48 * 13, idle(Integer.MAX_VALUE));
        assertTrue(cells.containsAll(first));
        assertEquals(cells, shapes);
        assertTrue(cells.contains(new Coords(12, 64, 0)));
        assertFalse(cells.contains(new Coords(0, 64, 12)));
        x += 40;
        tickQueryQueue();
        idle(Integer.MAX_VALUE);
        assertTrue(cells.contains(new Coords(40, 64, 0)));
    }

    @Test public void visibleSamplesOneFrontGridAndTheSurroundingSceneWithoutTurning() {
        var pose = view();
        for (double radius : List.of(24d, 32d)) {
            var scene = new SurveyScene(pose);
            var services = new ForgeAnirufQueries(() -> Optional.of(bound), self -> { throw new AssertionError(); },
                    this::body, this, scene::query, world -> new WorldEntitiesQueryResult(List.of()), scene, this, this, scene);
            try (var queue = services.getQueue()) {
                var references = new SceneReferenceResolver();
                var tool = new PerceptionMcpController(queue, services.getPerception(), references);
                var response = tool.perception(List.of(PerceptionSection.visible), radius, null, null, null, null);
                for (int i = 0; i < 5 && !response.isDone(); i++) queue.tick(++tick);
                assertTrue(response.isDone());
                var result = response.join();
                assertEquals(1, scene.grids);
                assertEquals(24, scene.extraRays);
                assertTrue(scene.closerGroundCells > 8);
                var summary = result.getSurroundings();
                assertTrue(summary.isSampleOnly());
                assertFalse(summary.isTurned());
                assertEquals(pose, view());
                assertEquals(8, summary.getSightDistance().size());
                assertEquals(0, summary.getUnknownRays().intValue());
                assertEquals(4.5, summary.getSightDistance().get(RelativeDirection.BEHIND).getLevel(), 0);
                assertTrue(summary.getLandmarks().stream().anyMatch(row -> row.getDirection() == RelativeDirection.BEHIND
                        && row.getTypeKey().equals("minecraft:stone")));
                assertTrue(result.getVisibleBlocks().stream().noneMatch(row -> row.getTypeKey().equals("minecraft:stone")));
                var tree = summary.getLandmarks().get(0);
                assertEquals(LandmarkKind.likely_tree, tree.getKind());
                assertEquals(RelativeDirection.AHEAD_LEFT, tree.getDirection());
                var front = result.getVisibleBlocks().get(0);
                assertEquals("minecraft:cherry_log", front.getTypeKey());
                var resolved = references.resolve(new SceneReferenceParam(front.getReferenceId(), bound, tick));
                assertEquals(7, resolved.getBlock().block().x());
                assertEquals(13, resolved.getBlock().block().z());
                System.out.printf("radius=%.0f closer_ground=%d extra_rays=%d landmarks=%s%n", radius,
                        scene.closerGroundCells, scene.extraRays, ModJson.stringify(summary.getLandmarks()));
            }
        }
    }

    @Test public void slicedSurveyCompletesTheSameGridWithAndWithoutIdleTime() {
        var pose = view();
        for (boolean idle : List.of(false, true)) {
            var scene = new SurveyScene(pose);
            var services = new ForgeAnirufQueries(() -> Optional.of(bound), self -> { throw new AssertionError(); },
                    this::body, this, scene, world -> new WorldEntitiesQueryResult(List.of()), scene, this, this, scene);
            try (var queue = services.getQueue()) {
                var references = new SceneReferenceResolver();
                var tool = new PerceptionMcpController(queue, services.getPerception(), references);
                var response = tool.perception(List.of(PerceptionSection.visible), 32d, null, null, null, null);
                int idleRays = 0;
                long start = tick;
                while (!response.isDone() && tick - start < SurveyLimits.SURVEY_TICKS + 5) {
                    queue.tick(++tick);
                    if (idle && !response.isDone()) {
                        int before = scene.frontRays;
                        queue.onIdle(new ServerIdleWindow() {
                            @Override public long tick() { return tick; }
                            @Override public boolean hasTime() { return scene.frontRays - before < 80; }
                        });
                        assertTrue(scene.frontRays - before <= 80);
                        idleRays += scene.frontRays - before;
                    }
                    // Let the detached selection and grouping jobs run between synthetic ticks.
                    if (!response.isDone()) LockSupport.parkNanos(5_000_000);
                }
                assertTrue(response.isDone());
                var result = response.join();
                System.out.printf("sliced idle=%s ticks=%d pages=%s idleRays=%d panorama=%d issues=%s%n",
                        idle, tick - start, scene.pages, idleRays, scene.extraRays, result.getIssues());
                assertTrue(result.getIssues().isEmpty());
                assertEquals(idle, idleRays > 0);
                assertTrue(scene.pages.stream().allMatch(n -> n <= SurveyLimits.FRONT_RAYS));
                assertEquals(49 * 25, scene.frontRays);
                assertEquals(scene.frontRays, scene.pages.stream().mapToInt(Integer::intValue).sum());
                assertEquals(24, scene.extraRays);
                var summary = result.getSurroundings();
                assertEquals(8, summary.getSightDistance().size());
                assertFalse(summary.isTurned());
                assertEquals(LandmarkKind.likely_tree, summary.getLandmarks().get(0).getKind());
                assertEquals(4.5, summary.getSightDistance().get(RelativeDirection.BEHIND).getLevel(), 0);
                assertTrue(result.getVisibleBlocks().stream().noneMatch(row -> row.getTypeKey().equals("minecraft:stone")));
                var front = result.getVisibleBlocks().get(0);
                assertEquals("minecraft:cherry_log", front.getTypeKey());
                var resolved = references.resolve(new SceneReferenceParam(front.getReferenceId(), bound, tick));
                assertEquals(7, resolved.getBlock().block().x());
                assertEquals(13, resolved.getBlock().block().z());
            }
        }
    }

    @Test public void lookAtWaitsForBodyReadbackThenMakesTheRearStoneAFrontReference() {
        var session = new TestSession();
        var scene = new SurveyScene(() -> {
            assertEquals(180, Math.abs(yaw), .001);
            assertEquals(0, pitch, .001);
            return view();
        });
        var services = new ForgeAnirufQueries(session::bound, self -> { throw new AssertionError(); },
                this::body, this, scene, world -> new WorldEntitiesQueryResult(List.of()), scene, this, this, scene);
        var references = new SceneReferenceResolver();
        try (var queue = services.getQueue();
                var behavior = new BehaviorRuntime(session)) {
            var looks = new LookBehavior(behavior, this::body, null, references, () -> tick);
            var tool = new PerceptionMcpController(queue, services.getPerception(), references,
                    looks.lookControl(players, Runnable::run));
            var look = new LookAtParam(180d, 10d, null, null, null, null);
            var response = tool.perception(List.of(PerceptionSection.visible), 32d, null, null, null, null, look);
            while (!response.isDone() && tick < 80) {
                var before = view();
                behavior.beforeTick();
                session.tick();
                tick++;
                session.travel(); // Commit the winning pulse before the survey reads the body.
                queue.tick(tick);
                if (!view().equals(before)) assertTrue(scene.pages.isEmpty());
                if (!response.isDone() && !scene.pages.isEmpty()) LockSupport.parkNanos(5_000_000);
            }
            assertTrue(response.isDone());
            var result = response.join();
            assertTrue(scene.pages.size() > 1);
            assertTrue(result.getLookAt().isTurned());
            assertTrue(result.getSurroundings().isTurned());
            assertEquals(yaw, result.getLookAt().getYaw(), .001);
            assertEquals(pitch, result.getLookAt().getPitch(), .001);
            var stone = result.getVisibleBlocks().stream()
                    .filter(row -> row.getTypeKey().equals("minecraft:stone")).findFirst().orElseThrow();
            assertEquals(RelativeDirection.AHEAD, stone.getDirection());
            var resolved = references.resolve(new SceneReferenceParam(stone.getReferenceId(), bound, tick));
            assertEquals(new Coords(0, 65, -5), resolved.getBlock().block());
            assertSame(AnirufTickDrivers.noOp(), session.tickDriver());
        }
    }

    @Test public void walkUsesTheObservationFrameAndReleasesItsRouteBeforeQueueShutdown() {
        var session = new TestSession();
        var queue = queries.getQueue();
        var param = new MoveParam(bound.dimensionKey(), ROUTE.getTarget());
        var environment = queue.submit(queries.getPerception().getEnvironment(), new EnvironmentParam());
        try (var behavior = new BehaviorRuntime(session)) {
            var moves = new MoveBehavior(behavior, this::body, queue, queries.getRoute(),
                    new MoveAccess(this, this::block, this, session, players), new SceneReferenceResolver(),
                    () -> tick);
            var move = moves.move(param).getCompletion().toCompletableFuture();
            behavior.beforeTick();
            session.tick();
            advance();
            assertTrue(environment.isDone());
            assertEquals(tick, environment.join().getSampleTick().longValue());
            assertEquals(1, geometryReads);
            assertFalse(cells.isEmpty());
            assertFalse(move.isDone());

            var next = queue.submit(queries.getPerception().getEnvironment(), new EnvironmentParam());
            behavior.close();
            assertEquals(MoveOutcome.CLOSED, move.getNow(null).getOutcome());
            assertSame(AnirufTickDrivers.noOp(), session.tickDriver());
            advance();
            assertTrue(cells.isEmpty());
            assertTrue(next.isDone());
            assertEquals(tick, next.join().getSampleTick().longValue());

            var pending = queue.submit(queries.getRoute(), ROUTE);
            assertFalse(pending.isDone());
            queue.close();
            assertTrue(pending.isCancelled());
        }
    }

    @Test public void moveToUsesExactCoordinatesBoundedExplorationAndObservedReferences() throws Exception {
        var session = new TestSession();
        session.backpack = new AnirufReadBackpackResult();
        var actions = new AnirufActionScheduler();
        var references = new SceneReferenceResolver();
        try (var fixture = movement(session, actions, references)) {
            var registry = registry(fixture.moves(), references);
            var still = call(registry, "move_to", "{\"x\":0.5,\"y\":64,\"z\":0.5}");
            drive(fixture.behavior(), session, still);
            var alreadyThere = assertReceipt(still, "ARRIVED");
            assertFalse(alreadyThere.get("started").getAsBoolean());
            assertEquals(0, alreadyThere.get("actual_displacement").getAsDouble(), 0);

            var exact = call(registry, "move_to", "{\"x\":2.25,\"y\":64,\"z\":0.5}");
            drive(fixture.behavior(), session, exact);
            assertReceipt(exact, "ARRIVED");
            assertEquals(2.25, x, .15);
            assertEquals(.5, z, .15);

            yaw = 0;
            double beforeX = x, beforeZ = z;
            var explore = call(registry, "move_to", "{\"explore\":true,\"direction\":\"forward\",\"radius\":2}");
            drive(fixture.behavior(), session, explore);
            var target = assertReceipt(explore, "ARRIVED").getAsJsonObject("selected_target");
            double dx = target.get("x").getAsDouble() - beforeX;
            double dz = target.get("z").getAsDouble() - beforeZ;
            assertTrue(dz >= Math.abs(dx) && Math.hypot(dx, dz) <= 2);

            var free = call(registry, "move_to", "{\"explore\":true}");
            drive(fixture.behavior(), session, free);
            assertReceipt(free, "ARRIVED");

            var observation = call(registry, "perception", "{\"sections\":[\"visible\"]}");
            drive(fixture.behavior(), session, observation);
            var landmark = ModJson.toTree(observation.join()).getAsJsonObject().getAsJsonArray("visible_blocks").get(0)
                    .getAsJsonObject();
            var reference = landmark.get("reference_id").getAsString();
            assertTrue(reference.startsWith("obs_"));
            yaw += 90;
            var near = call(registry, "move_to", "{\"reference_id\":\"" + reference + "\",\"radius\":1.5}");
            drive(fixture.behavior(), session, near);
            assertReceipt(near, "ARRIVED");
            assertTrue(Math.hypot(x - .5, z - .5) <= 1.5);

            beforeX = x;
            beforeZ = z;
            var withinDefault = call(registry, "move_to", "{\"reference_id\":\"" + reference + "\"}");
            drive(fixture.behavior(), session, withinDefault);
            var arrived = assertReceipt(withinDefault, "ARRIVED");
            assertFalse(arrived.get("started").getAsBoolean());
            assertEquals(Math.hypot(x - beforeX, z - beforeZ), arrived.get("actual_displacement").getAsDouble(), 1.e-6);

            session.bind(bound.entity());
            var stale = call(registry, "move_to", "{\"reference_id\":\"" + reference + "\"}");
            drive(fixture.behavior(), session, stale);
            var rejected = ModJson.toTree(stale.join()).getAsJsonObject();
            assertFalse(rejected.get("success").getAsBoolean());
            assertFalse(rejected.get("started").getAsBoolean());
            assertEquals("STALE_BINDING", rejected.get("stop_reason").getAsString());
        }
    }

    @Test public void walkKeepsItsWorldHeadingWhenAnotherActionWinsLook() throws Exception {
        var session = new TestSession();
        var actions = new AnirufActionScheduler();
        var references = new SceneReferenceResolver();
        try (var fixture = movement(session, actions, references)) {
            var registry = registry(fixture.moves(), references);
            var step = call(registry, "walk", "{\"angle\":-135.5,\"distance\":2}");
            for (int frame = 0; frame < 120 && !step.isDone(); frame++) {
                var look = new MotionLookIntent();
                look.setYaw(45f + frame * 16);
                look.setPitch(14f);
                actions.submit(new ActionOffer(900, ActionLane.LOOK, 100, sink -> MotionActuation.applyLook(sink, look)));
                frame(fixture.behavior(), session);
            }
            assertTrue(step.isDone());
            var receipt = assertReceipt(step, "COMPLETED");
            assertEquals(2, receipt.get("forward_progress").getAsDouble(), .081);
            assertEquals(14f, pitch, 0);
            double heading = Math.toRadians(-135.5);
            assertEquals(-2 * Math.sin(heading), x - .5, .1);
            assertEquals(2 * Math.cos(heading), z - .5, .1);
        }
    }

    private MovementFixture movement(TestSession session, AnirufActionScheduler actions,
            SceneReferenceResolver references) {
        var behavior = new BehaviorRuntime(session, actions);
        var moves = new MoveBehavior(behavior, this::body, queries.getQueue(), queries.getRoute(),
                new MoveAccess(this, this::block, this, session, players), references, () -> tick);
        return new MovementFixture(behavior, moves);
    }

    private McpToolRegistry registry(MoveBehavior moves, SceneReferenceResolver references) {
        var controllers = Map.of(PerceptionMcpController.class,
                new PerceptionMcpController(queries.getQueue(), queries.getPerception(), references),
                MoveMcpController.class, new MoveMcpController(moves, Runnable::run));
        return ConsoleMcpWiring.agentRegistry(null, getClass().getClassLoader(), controllers::get);
    }

    private record MovementFixture(BehaviorRuntime behavior, MoveBehavior moves) implements AutoCloseable {
        @Override public void close() { behavior.close(); }
    }

    private CompletableFuture<?> call(McpToolRegistry registry, String name, String arguments) throws Exception {
        var entry = registry.find(name);
        assertNotNull(name, entry);
        return (CompletableFuture<?>) registry.invokeGuarded(entry, ModJson.parseObject(arguments));
    }

    private static JsonObject assertReceipt(CompletableFuture<?> response, String outcome) {
        var receipt = ModJson.toTree(response.join()).getAsJsonObject();
        assertEquals(receipt.toString(), outcome, receipt.get("outcome").getAsString());
        assertEquals("EXECUTION", receipt.get("stage").getAsString());
        assertTrue(receipt.get("success").getAsBoolean());
        return receipt;
    }

    private void drive(BehaviorRuntime behavior, TestSession session, CompletableFuture<?> response) {
        for (int frame = 0; frame < 500 && !response.isDone(); frame++) {
            frame(behavior, session);
            if (cells.isEmpty()) LockSupport.parkNanos(1_000_000);
        }
        assertTrue("Tool did not return a result", response.isDone());
    }

    private void frame(BehaviorRuntime behavior, TestSession session) {
        behavior.beforeTick();
        session.tick();
        tickQueryQueue();
        session.travel();
    }

    private BlockSnapshot block(BlockRef ref) {
        return new BlockSnapshot(ref, ref.block().y() != 63, type(ref.block()));
    }

    private VisionQueryResult sight() {
        var view = view();
        var landmark = new VisionBlockHit(new BlockRef(bound.dimensionKey(), new Coords(0, 63, 0)), 2.0,
                Map.of(InteractBlockFace.UP, VecCoords.of(.5, 64, .5)));
        return new VisionQueryResult(view.eyePosition(), yaw, pitch, Optional.empty(), List.of(), List.of(landmark));
    }

    private EntityView view() {
        return new EntityView(yaw, pitch, VecCoords.of(x, 65.62, z), Optional.empty(), Optional.empty());
    }

    private EntitySnapshot body(EntityRef entity) {
        assertSame(server, Thread.currentThread());
        var placement = new EntityPlacement(VecCoords.of(x, 64, z),
                new Coords((int) Math.floor(x), 64, (int) Math.floor(z)), 10_000 + tick, 0);
        return new EntitySnapshot(entity, true, placement,
                new EntityIdentity(entity.uuid(), "Aniruf", "minecraft:player"),
                new EntityKinematics(VecCoords.of(vx, 0, vz), true, false, false),
                Optional.of(view()), Optional.empty());
    }

    private final class TestSession implements AnirufSession, AnirufMotionAccess, AnirufBackpackAccess {
        private final AnirufSessionPulseEnrichment enrichment = new AnirufSessionPulseEnrichment();
        private AnirufTickDriver driver = AnirufTickDrivers.noOp();
        private AnirufTickSinkCollector sink;
        private AnirufReadBackpackResult backpack;
        @Override public Optional<AnirufRef> bound() { return Optional.ofNullable(bound); }
        @Override public void bind(EntityRef body) { bound = new AnirufRef(body); }
        @Override public void clear() { bound = null; }
        @Override public void tick() {
            sink = AnirufTickSinkCollector.create();
            driver.tick(bound, tick + 1, sink);
        }
        @Override public void setTickDriver(AnirufTickDriver value) { driver = value; }
        @Override public AnirufTickDriver tickDriver() { return driver; }

        void travel() {
            var control = AnirufControlResolver.resolve(tick, sink.controlOffers());
            enrichment.enrich(bound, tick, sink, control, view(), ignored -> Optional.empty());
            sink.pulses().commitPulses(new AnirufAccessPorts(bound, this, null, null));
            var axes = control.forViewYaw(yaw);
            double sin = Math.sin(Math.toRadians(yaw));
            double cos = Math.cos(Math.toRadians(yaw));
            vx += (cos * axes.strafe() - sin * axes.forward()) * .098;
            vz += (cos * axes.forward() + sin * axes.strafe()) * .098;
            x += vx;
            z += vz;
            vx *= .546;
            vz *= .546;
        }

        @Override public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
            yaw = param.getYaw();
            pitch = param.getPitch();
            return new AnirufLookResult();
        }

        @Override public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
            return new AnirufBodyTurnResult();
        }

        @Override public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            throw new AssertionError("Expected staged control");
        }

        @Override public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
            throw new AssertionError("Unexpected jump on flat terrain");
        }

        @Override public AnirufReadBackpackResult readBackpack(AnirufRef self) {
            if (backpack != null) return backpack;
            throw new AssertionError("Public movement must not require placement stock");
        }

        @Override public AnirufSelectHotbarResult selectHotbarSlot(AnirufRef self, AnirufSelectHotbarParam param) {
            throw new AssertionError("Public movement must not change hotbar slots");
        }
    }

    @Test public void lightQueriesShareTheFirstTerrainFrameAndRebindingInvalidatesPendingWork() {
        var queue = queries.getQueue();
        var route = queue.submit(queries.getRoute(), ROUTE);
        var posture = queue.submit(queries.getPosture(), new PostureParam(false));
        var environment = queue.submit(queries.getPerception().getEnvironment(), new EnvironmentParam());
        advance();
        assertFalse(route.isDone());
        assertTrue(posture.isDone());
        assertTrue(environment.isDone());
        assertEquals(posture.join().getSampleTick(), environment.join().getSampleTick());
        assertEquals("minecraft:stone", environment.join().getBelowFeet().getTypeKey());
        assertEquals(1, geometryReads);

        var body = bound.entity();
        bound = new AnirufRef(body);
        advance();
        assertTrue(route.isCompletedExceptionally());
        var pending = queue.submit(queries.getExplore(), new ExploreParam(BOUNDS));
        advance();
        bound = null;
        advance();
        assertTrue(pending.isCompletedExceptionally());
        assertEquals(2, readsPerTick.size());

        bound = new AnirufRef(body);
        var last = queue.submit(queries.getRoute(), ROUTE);
        queue.close();
        assertTrue(last.isCancelled());
        assertTrue(queue.submit(queries.getRoute(), ROUTE).isCompletedExceptionally());
    }

    @Test public void concurrentSearchesShareOneTerrainPassWithoutChangingResults() {
        long[] serial = new long[20];
        long[] parallel = new long[serial.length];
        for (int i = -5; i < serial.length; i++) {
            long one = runSearches(false);
            long together = runSearches(true);
            if (i >= 0) {
                serial[i] = one;
                parallel[i] = together;
            }
        }
        report("sequential", serial);
        report("parallel", parallel);
        System.out.println("Parallel terrain cells and shapes per sampling tick (each): " + readsPerTick);
    }

    private long runSearches(boolean parallel) {
        var queue = queries.getQueue();
        readsPerTick.clear();
        geometryReads = 0;
        long started = System.nanoTime();
        var route = queue.submit(queries.getRoute(), ROUTE);
        if (!parallel) await(route);
        var range = queue.submit(queries.getReachable(), new ReachableParam(BOUNDS, List.of()));
        if (!parallel) await(range);
        var explore = queue.submit(queries.getExplore(), new ExploreParam(BOUNDS));
        await(CompletableFuture.allOf(route, range, explore));
        long elapsed = System.nanoTime() - started;

        assertEquals(REACHED, route.join().getStatus());
        assertEquals(2., route.join().getCost(), 0);
        assertEquals(COMPLETE, range.join().getStatus());
        assertEquals(COMPLETE, explore.join().getStatus());
        assertEquals(List.of(3, 49, 49), List.of(
                route.join().getExpanded(), range.join().getExpanded(), explore.join().getExpanded()));
        int passes = parallel ? 1 : 3;
        assertEquals(passes, geometryReads);
        assertEquals(891 * passes, readsPerTick.stream().mapToInt(Integer::intValue).sum());
        assertEquals(7 * passes, readsPerTick.size());
        for (int i = 0; i < passes; i++) {
            assertEquals(List.of(132, 132, 132, 132, 132, 132, 99), readsPerTick.subList(7 * i, 7 * i + 7));
        }
        return elapsed;
    }

    private static void report(String mode, long[] times) {
        Arrays.sort(times);
        int mid = times.length / 2;
        int p95 = (int) Math.ceil(.95 * times.length) - 1;
        System.out.printf("%s n=%d batch median=%.3f ms p95=%.3f ms%n", mode, times.length,
                (times[(times.length - 1) / 2] + times[mid]) / 2e6, times[p95] / 1e6);
    }

    private void await(CompletableFuture<?> result) {
        long started = System.nanoTime();
        while (!result.isDone()) {
            assertTrue("Query stalled", System.nanoTime() - started < QueryLimits.TIMEOUT.toNanos());
            advance();
            // Let workers run between synthetic ticks. Timing includes this polling overhead.
            if (cells.isEmpty() && !result.isDone()) LockSupport.parkNanos(10_000);
        }
        result.join();
    }

    private void advance() {
        tickQueryQueue();
        assertTrue(cells.size() <= NavigationLimits.COLUMNS_PER_SLICE * 11);
        if (!cells.isEmpty()) readsPerTick.add(cells.size());
    }

    private void tickQueryQueue() {
        cells.clear();
        shapes.clear();
        queries.getQueue().tick(++tick);
        assertEquals(cells, shapes);
        int reads = cells.size() + shapes.size();
        assertTrue(reads <= QueryLimits.UNITS_PER_TICK);
        assertTrue(reads <= QueryLimits.UNITS_PER_TICK - QueryLimits.PENDING);
    }

    @Override public EntityGeometryView geometry(EntityRef entity) {
        assertSame(server, Thread.currentThread());
        assertEquals(bound.entity(), entity);
        geometryReads++;
        return new EntityGeometryView("standing", .6f, 1.8f, 1.62f,
                new Box3d(x - .3, 64, z - .3, x + .3, 65.8, z + .3));
    }

    @Override public Optional<WorldBounds> bounds(String dimensionKey) {
        assertSame(server, Thread.currentThread());
        assertEquals(bound.dimensionKey(), dimensionKey);
        return Optional.of(new WorldBounds(-64, 320, -100., -100., 100., 100.));
    }

    private static String type(Coords position) {
        return position.y() == 63 ? "minecraft:stone" : "minecraft:air";
    }

    @Override public TerrainQueryResult sample(TerrainQueryParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(bound.dimensionKey(), param.getDimensionKey());
        var from = param.getMin();
        var column = new ArrayList<TerrainCell>();
        for (int y = from.y(); y <= param.getMax().y(); y++) {
            var point = new Coords(from.x(), y, from.z());
            assertTrue("Duplicate terrain read in one tick", cells.add(point));
            column.add(new TerrainCell(point, LOADED, type(point), y != 63));
        }
        return new TerrainQueryResult(column);
    }

    @Override public Optional<TerrainRevision> watch(BlockRef block) {
        int version = revision;
        return tracked ? Optional.of(() -> revision == version) : Optional.empty();
    }

    @Override public CollisionShapeResult shape(CollisionShapeParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(bound.entity(), param.getActor());
        var p = param.getBlock().block();
        assertTrue("Duplicate shape read in one tick", shapes.add(p));
        return new CollisionShapeResult(LOADED, p.y() == 63
                ? List.of(new Box3d(p.x(), 63, p.z(), p.x() + 1, 64, p.z() + 1)) : List.of(), tracked);
    }

    @Override public TerrainStatus status(BlockRef block) { return LOADED; }
    @Override public CollisionQueryResult query(CollisionQueryParam param) {
        assertSame(server, Thread.currentThread());
        var box = param.getBox();
        var support = new Box3d(box.minX(), 63, box.minZ(), box.maxX(), 64, box.maxZ());
        return new CollisionQueryResult(LOADED, box.minY() < 64, false, List.of(support));
    }
    @Override public Optional<List<EntityEffectView>> effects(EntityRef entity) { throw new AssertionError(); }
    @Override public Optional<EntityEquipmentView> equipment(EntityRef entity) { throw new AssertionError(); }
    @Override public Optional<AnirufItemStackView> droppedItem(EntityRef entity) { throw new AssertionError(); }
}
