package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.WalkDirection.FORWARD;
import static mcbot.aniruf.behavior.runtime.MoveMcpControllerTest.drive;
import static mcbot.common.information.enums.ParamTag.*;
import static mcbot.common.information.enums.RelationKind.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.enums.MoveStage;
import mcbot.aniruf.behavior.move.enums.WalkDirection;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.InfoRelations;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.domain.InfoCallParam;
import mcbot.common.information.domain.InfoRelation;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.information.enums.RelationKind;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Before;
import org.junit.Test;

public class MoveToRelationsTest {
    private InfoRelations relations;

    @Before public void bind() throws ReflectiveOperationException {
        relations = InfoRelations.bind(MoveMcpController.class.getMethod("moveTo", Double.class, Double.class,
                Double.class, Boolean.class, Double.class, WalkDirection.class, Double.class, String.class));
    }

    private List<InfoRelation> resolve(WalkResult result, Object... args) {
        return relations.resolve(new InfoCallParam(args, result));
    }

    private static Set<String> inputs(List<InfoRelation> edges, RelationKind kind, String path) {
        return edges.stream().filter(edge -> edge.getKind() == kind && path.equals(edge.getOutputPath()))
                .map(InfoRelation::getInputName).collect(Collectors.toSet());
    }

    @Test public void coordinateArrivalAtRestKeepsAllAxesAndOnlyMeasuredFeet() throws Exception {
        try (var world = new MoveWorld()) {
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var pending = move.moveTo(.5, 64., .5, null, null, null, null, null);
            drive(world.body, pending);
            var result = pending.join();
            assertFalse(result.isStarted());
            assertEquals(ARRIVED, result.getOutcome());
            assertNull(result.getSelectedTarget());
            var edges = resolve(result, .5, 64., .5, null, null, null, null, null);
            assertEquals(3, edges.size());
            assertEquals(Set.of("x", "y", "z"), inputs(edges, MEASURED_BY, "finalFeet"));
            for (var edge : edges) assertEquals(List.of(DESTINATION, POSITION), edge.getInputTags());
            assertTrue(resolve(result, .5, 64., null, null, null, null, null, null).isEmpty());
        }
    }

    @Test public void directionalMoveEchoesOnlyItsRequestAndMeasuresArrival() throws Exception {
        try (var world = new MoveWorld()) {
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var pending = move.moveTo(null, null, null, null, null, FORWARD, 6., null);
            drive(world.body, pending);
            var result = pending.join();
            assertEquals(ARRIVED, result.getOutcome());
            assertNull(result.getSelectedTarget());
            var edges = resolve(result, null, null, null, null, null, FORWARD, 6., null);
            assertEquals(3, edges.size());
            assertEquals(Set.of("distance"), inputs(edges, APPLIES, "requestedDistance"));
            assertEquals(Set.of("direction", "distance"), inputs(edges, MEASURED_BY, "finalFeet"));
            assertTrue(resolve(result, null, null, null, null, null, FORWARD, 7., null).isEmpty());
        }
    }

    @Test public void explorationSelectsWithinOnlyTheSuppliedConstraints() throws Exception {
        try (var world = new MoveWorld()) {
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var pending = move.moveTo(null, null, null, true, 4., FORWARD, null, null);
            drive(world.body, pending);
            var result = pending.join();
            assertNotNull(result.getSelectedTarget());
            var edges = resolve(result, null, null, null, true, 4., FORWARD, null, null);
            assertEquals(3, edges.size());
            assertEquals(Set.of("explore"), inputs(edges, SELECTS, "selectedTarget"));
            assertEquals(Set.of("radius", "direction"), inputs(edges, CONSTRAINS, "selectedTarget"));
            assertTrue(resolve(result, null, null, null, true, 4., FORWARD, 6., null).isEmpty());
        }
    }

    @Test public void referenceConstrainsLandingPointAndMayFailWithoutSelectingOne() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var ref = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            body.entityPositions.put(ref, VecCoords.of(4.5, 64, .5));
            var frame = new SceneObservationFrame(0L, VecCoords.of(.5, 64, .5), body.yaw, body.pitch);
            var id = body.references.entity(body.bound().orElseThrow(), frame, ref);
            var pending = move.moveTo(null, null, null, null, 1., null, null, id);
            drive(body, pending);
            var result = pending.join();
            assertEquals(new Vec3d(3.5, 64, .5), result.getSelectedTarget());
            var edges = resolve(result, null, null, null, null, 1., null, null, id);
            assertEquals(2, edges.size());
            assertEquals(Set.of("referenceId", "radius"), inputs(edges, CONSTRAINS, "selectedTarget"));
            var reference = edges.stream().filter(e -> e.getInputName().equals("referenceId")).findFirst().orElseThrow();
            assertEquals(List.of(TARGET, REFERENCE), reference.getInputTags());
            assertEquals(List.of(TARGET, POSITION, CURRENT), reference.getOutputTags());
            var unknown = move.moveTo(null, null, null, null, null, null, null, "unknown");
            drive(body, unknown);
            assertEquals(REFERENCE_INVALID, unknown.join().getOutcome());
            assertTrue(resolve(unknown.join(), null, null, null, null, null, null, null, "unknown").isEmpty());
        }
    }

    @Test public void failedOrPartialMovesCannotTurnOldTargetsOrEqualDistancesIntoArrival() {
        var old = new Vec3d(5, 64, 0);
        var failed = new WalkResult(false, REFERENCE_INVALID, MoveStage.GOAL, true, Vec3d.ZERO, old,
                5., null, null, "REFERENCE_OUT_OF_RANGE", old, Vec3d.ZERO, null);
        assertTrue(resolve(failed, null, null, null, null, 2., null, null, "obs_A").isEmpty());
        var partial = new WalkResult(false, PARTIAL, MoveStage.EXECUTION, true, Vec3d.ZERO, old,
                5., 5., 5., "TRIP_LIMIT", null, null, null);
        var edges = resolve(partial, null, null, null, null, null, FORWARD, 5., null);
        assertEquals(1, edges.size());
        assertEquals(Set.of("distance"), inputs(edges, APPLIES, "requestedDistance"));
        assertTrue(resolve(partial, 5., 64., 0., null, null, null, null, null).isEmpty());
    }

    @Test public void sharedWalkReceiptDoesNotInheritMoveToRules() throws ReflectiveOperationException {
        assertTrue(InfoRelations.bind(MoveMcpController.class.getMethod("walk", double.class, double.class))
                .declarations().isEmpty());
        assertArrayEquals(new ParamTag[]{DISTANCE},
                MoveToParam.class.getDeclaredField("distance").getAnnotation(InfoParam.class).value());
    }
}
