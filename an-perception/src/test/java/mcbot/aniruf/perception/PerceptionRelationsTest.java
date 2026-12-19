package mcbot.aniruf.perception;

import static mcbot.common.information.enums.RelationKind.*;
import static org.junit.Assert.*;

import com.google.gson.Gson;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.nearby.domain.EntityLocation;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.common.information.InfoRelations;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.annotation.InfoValue;
import mcbot.common.information.domain.InfoCallParam;
import mcbot.common.information.domain.InfoRelation;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.information.enums.RelationKind;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import org.junit.Before;
import org.junit.Test;

public class PerceptionRelationsTest extends ObservationFixture {
    private final PerceptionMcpController controller = new PerceptionMcpController(queue, queries);
    private InfoRelations relations;
    private long tick = 10;

    @Before public void bindTool() throws ReflectiveOperationException {
        relations = InfoRelations.bind(PerceptionMcpController.class.getMethod("perception", List.class,
                Double.class, SurveyDirection.class, Double.class, Double.class, Double.class));
    }

    private List<InfoRelation> observeSections(List<PerceptionSection> sections, Double radius,
                                              SurveyDirection direction, Double x, Double y, Double z) {
        var pending = controller.perception(sections, radius, direction, x, y, z);
        for (int i = 0; i < 20 && !pending.isDone(); i++) queue.tick(tick++);
        assertTrue(pending.isDone());
        var args = new Object[]{sections, radius, direction, x, y, z};
        return relations.resolve(new InfoCallParam(args, pending.join()));
    }

    private static Set<String> outputs(List<InfoRelation> edges, String input, RelationKind kind) {
        return edges.stream().filter(edge -> edge.getInputName().equals(input) && edge.getKind() == kind)
                .map(InfoRelation::getOutputPath).collect(Collectors.toSet());
    }

    @Test public void requestedLookIsMeasuredOnlyByTheVerifiedPose() throws Exception {
        var binding = InfoRelations.bind(PerceptionMcpController.class.getMethod("perception", List.class,
                Double.class, SurveyDirection.class, Double.class, Double.class, Double.class, LookAtParam.class));
        var tool = new PerceptionMcpController(queue, queries, new SceneReferenceResolver(),
                (param, sample) -> sample.apply(new LookAtResult(false, yaw, pitch)));
        var target = new LookAtParam(0., null, null, null, null, null);
        var sections = List.of(PerceptionSection.visible);
        var pending = tool.perception(sections, null, null, null, null, null, target);
        for (int i = 0; i < 20 && !pending.isDone(); i++) queue.tick(tick++);
        var args = new Object[]{sections, null, null, null, null, null, target};
        var edges = binding.resolve(new InfoCallParam(args, pending.getNow(null)));
        assertEquals(Set.of("lookAt"), outputs(edges, "lookAt", MEASURED_BY));
        assertEquals(Set.of("surroundings"), outputs(edges, "lookAt", CONSTRAINS));
    }

    @Test public void separatesSelectionFromRangeAndViewConstraints() {
        var edges = observeSections(List.of(PerceptionSection.body, PerceptionSection.nearby, PerceptionSection.visible),
                6., SurveyDirection.forward, null, null, null);
        assertEquals(Set.of("applied.sections"), outputs(edges, "sections", APPLIES));
        assertEquals(Set.of("body", "nearby", "visibleEntities", "visibleBlocks", "surroundings"), outputs(edges, "sections", SELECTS));
        assertEquals(Set.of("applied.radius"), outputs(edges, "radius", APPLIES));
        assertEquals(Set.of("nearby", "visibleEntities", "visibleBlocks", "surroundings"), outputs(edges, "radius", CONSTRAINS));
        assertEquals(Set.of("applied.direction"), outputs(edges, "direction", APPLIES));
        assertEquals(Set.of("visibleEntities", "visibleBlocks", "surroundings"), outputs(edges, "direction", CONSTRAINS));
        var range = edges.stream().filter(edge -> edge.getOutputPath().equals("applied.radius")).findFirst().orElseThrow();
        assertEquals(List.of(ParamTag.RANGE), range.getInputTags());
        assertEquals(List.of(List.of(ParamTag.CURRENT, ParamTag.CONSTRAINT)), range.getOutputParents());
        assertEquals(List.of(ParamTag.RANGE), range.getOutputTags());
    }

    @Test public void equalCoordinatesHaveDistinctAppliedEndpointsAndTargetOnlyTheRequestedBlock() {
        var edges = observeSections(List.of(PerceptionSection.block), 8., SurveyDirection.forward, 0., 0., 0.);
        assertEquals(Set.of("block"), outputs(edges, "sections", SELECTS));
        for (var axis : List.of("x", "y", "z")) {
            assertEquals(Set.of("applied." + axis), outputs(edges, axis, APPLIES));
            assertEquals(Set.of("block"), outputs(edges, axis, TARGETS));
        }
        assertEquals(Set.of("block.visibility", "block.faces"), outputs(edges, "radius", CONSTRAINS));
        assertFalse(edges.stream().anyMatch(edge -> edge.getInputName().equals("direction")));
    }

    @Test public void omitsRemovedSectionsAndDefaultsAcrossSuccessiveCalls() {
        var edges = observeSections(List.of(PerceptionSection.nearby, PerceptionSection.block),
                null, SurveyDirection.left, 1., null, 1.);
        assertEquals(2, edges.size());
        assertEquals(Set.of("nearby"), outputs(edges, "sections", SELECTS));
        assertEquals(Set.of("applied.sections"), outputs(edges, "sections", APPLIES));
        assertTrue(observeSections(List.of(), null, null, null, null, null).isEmpty());
        assertTrue(observeSections(null, null, null, null, null, null).isEmpty());
    }

    @Test public void emptySampleStillAnswersTheSelectedSection() {
        entries.clear();
        var edges = observeSections(List.of(PerceptionSection.nearby), 6., null, null, null, null);
        assertEquals(Set.of("nearby"), outputs(edges, "sections", SELECTS));
        assertEquals(Set.of("nearby"), outputs(edges, "radius", CONSTRAINS));
    }

    @Test public void distinguishesSectionsAndSimilarlyShapedEvidence() throws ReflectiveOperationException {
        var displayLists = Set.of("nearby", "visibleEntities", "visibleBlocks");
        for (var field : PerceptionResult.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            var info = field.getAnnotation(InfoParam.class);
            assertNotNull(field.getName(), info);
            assertEquals(field.getName(), displayLists.contains(field.getName()), info.filterable());
            assertEquals(field.getName(), displayLists.contains(field.getName()), info.sortable());
        }
        var list = PerceptionResult.class.getDeclaredField("nearby").getAnnotation(InfoParam.class);
        assertArrayEquals(new ParamTag[]{ParamTag.EVIDENCE}, list.value());
        for (var name : List.of("visibleEntities", "visibleBlocks")) {
            var field = PerceptionResult.class.getDeclaredField(name).getAnnotation(InfoParam.class);
            assertArrayEquals(new ParamTag[]{ParamTag.EVIDENCE, ParamTag.VISIBILITY}, field.value());
        }
        assertArrayEquals(new MethodTag[]{MethodTag.VISION},
                PerceptionSection.class.getField("visible").getAnnotation(InfoValue.class).value());
        assertArrayEquals(new MethodTag[]{MethodTag.ENTITY},
                PerceptionResult.class.getDeclaredField("nearby").getAnnotation(InfoEntity.class).value());
        assertArrayEquals(new MethodTag[]{MethodTag.VISION, MethodTag.ENTITY},
                PerceptionResult.class.getDeclaredField("visibleEntities").getAnnotation(InfoEntity.class).value());
        assertArrayEquals(new MethodTag[]{MethodTag.VISION, MethodTag.BLOCK},
                PerceptionResult.class.getDeclaredField("visibleBlocks").getAnnotation(InfoEntity.class).value());
        var clock = PerceptionResult.class.getDeclaredField("visionTick");
        assertArrayEquals(new MethodTag[]{MethodTag.VISION}, clock.getAnnotation(InfoEntity.class).value());
        assertEquals(InfoUnit.TICK, clock.getAnnotation(InfoParam.class).unit());
        assertArrayEquals(new MethodTag[]{MethodTag.VISION, MethodTag.ENTITY, MethodTag.OBSERVATION},
                PerceptionResult.VisibleEntityView.class.getDeclaredField("hit").getAnnotation(InfoEntity.class).value());
        assertArrayEquals(new MethodTag[]{MethodTag.VISION, MethodTag.BLOCK, MethodTag.OBSERVATION},
                PerceptionResult.VisibleBlockView.class.getDeclaredField("block").getAnnotation(InfoEntity.class).value());
    }

    @Test public void keepsNearbySampleEvidencePrivateAndPreservesThePublicProjection() throws Exception {
        var pending = controller.perception(List.of(PerceptionSection.nearby), null, null, null, null, null);
        queue.tick(tick);
        var result = pending.getNow(null);
        assertNotNull(result);
        assertSame(self, evidence(result, "binding", ParamTag.SUBJECT, ParamTag.REFERENCE));
        assertEquals(tick, evidence(result, "sampleTick", ParamTag.SAMPLE_TICK));
        assertNull(evidence(result, "visionTick", ParamTag.SAMPLE_TICK, ParamTag.CURRENT));
        assertEquals(positions.get(self.entity()), evidence(result, "origin", ParamTag.POSITION, ParamTag.ENTITY_ORIGIN));
        var first = result.getNearby().get(0);
        var point = (EntityLocation) evidence(first, "location", ParamTag.POSITION, ParamTag.EVIDENCE);
        assertEquals(seen, point.getEntity());
        assertSame(positions.get(seen), point.getPosition());
        assertPublicProjection(result);

        var other = controller.perception(List.of(PerceptionSection.body), null, null, null, null, null);
        queue.tick(++tick);
        var bodyOnly = other.getNow(null);
        assertNotNull(bodyOnly);
        assertNull(evidence(bodyOnly, "binding", ParamTag.SUBJECT, ParamTag.REFERENCE));
        assertNull(evidence(bodyOnly, "sampleTick", ParamTag.SAMPLE_TICK));
        assertNull(evidence(bodyOnly, "origin", ParamTag.POSITION, ParamTag.ENTITY_ORIGIN));
    }

    @Test public void visionOnlyKeepsOriginalHitsPrivateWithoutNearbyEvidence() throws Exception {
        fieldEntityHit = new VisionEntityHit(seen, 1d, positions.get(seen), true);
        var pending = controller.perception(List.of(PerceptionSection.visible), null, null, null, null, null);
        for (int i = 0; i < 5 && !pending.isDone(); i++) queue.tick(tick++);
        var result = pending.getNow(null);
        assertNotNull(result);
        assertEquals(1, scans);
        assertEquals(0, lookups);
        assertSame(self, evidence(result, "binding", ParamTag.SUBJECT, ParamTag.REFERENCE));
        assertEquals(tick - 1, evidence(result, "visionTick", ParamTag.SAMPLE_TICK, ParamTag.CURRENT));
        assertNull(evidence(result, "sampleTick", ParamTag.SAMPLE_TICK));
        assertNull(evidence(result, "origin", ParamTag.POSITION, ParamTag.ENTITY_ORIGIN));
        var visible = result.getVisibleEntities().get(0);
        assertEquals(Visibility.VISIBLE, visible.getVisibility());
        assertTrue(visible.getRisk() > 0);
        assertSame(fieldEntityHit, evidence(visible, "hit", ParamTag.VISIBILITY, ParamTag.EVIDENCE));
        assertSame(floor, evidence(result.getVisibleBlocks().get(0), "block", ParamTag.VISIBILITY, ParamTag.EVIDENCE));
        assertPublicProjection(result);
    }

    @Test public void deferredNearbyDoesNotChangeTheVisionClockOrInventHits() throws Exception {
        var pending = controller.perception(List.of(PerceptionSection.visible, PerceptionSection.nearby),
                null, null, null, null, null);
        for (int i = 0; i < 5 && scans == 0; i++) queue.tick(tick++);
        assertEquals(1, scans);
        assertEquals(0, lookups);
        assertFalse(pending.isDone());
        queue.tick(tick);
        var result = pending.getNow(null);
        assertNotNull(result);
        assertEquals(1, scans);
        assertEquals(1, lookups);
        assertSame(self, evidence(result, "binding", ParamTag.SUBJECT, ParamTag.REFERENCE));
        assertEquals(tick - 1, evidence(result, "visionTick", ParamTag.SAMPLE_TICK, ParamTag.CURRENT));
        assertEquals(tick, evidence(result, "sampleTick", ParamTag.SAMPLE_TICK));
        var rows = result.getVisibleEntities();
        assertEquals(3, rows.size());
        var hit = (VisionEntityHit) evidence(rows.get(0), "hit", ParamTag.VISIBILITY, ParamTag.EVIDENCE);
        assertSame(seen, hit.entity());
        assertNull(hit.hostileToObserver());
        for (var row : rows.subList(1, rows.size())) {
            assertEquals(Visibility.NOT_OBSERVED, row.getVisibility());
            assertNull(row.getReferenceId());
            assertNull(evidence(row, "hit", ParamTag.VISIBILITY, ParamTag.EVIDENCE));
        }
        assertPublicProjection(result);
    }

    private static void assertPublicProjection(PerceptionResult result) {
        var rows = result.getNearby().stream().map(row -> new PerceptionResult.EntityView(
                row.getTypeKey(), row.getDistance(), row.getDirection(), row.getReferenceId())).toList();
        var entities = result.getVisibleEntities().stream().map(row -> new PerceptionResult.VisibleEntityView(
                row.getTypeKey(), row.getDistance(), row.getDirection(), row.getVisibility(), row.getReferenceId(),
                null, row.getRisk(), null, null, row.getObservationMode(), row.getDeltaFromEye(),
                row.getMeasuredVelocity(), row.getVelocitySampleClientTick())).toList();
        var blocks = result.getVisibleBlocks().stream().map(row -> new PerceptionResult.VisibleBlockView(
                row.getTypeKey(), row.getDistance(), row.getDirection(), row.getReferenceId())).toList();
        var publicView = new PerceptionResult(result.getApplied(), result.getIssues(), result.isTruncated(), result.getLookAt(),
                result.getBody(), rows, entities, blocks, result.getBlock(), null, null, null, null,
                null, result.getSurroundings(), result.getSenses(), result.getRecent(),
                result.getClimate(), result.getEnvironment(), result.getEvents(), result.getInventory(), result.getEquipment(),
                result.getDrops(), result.getGroups(), result.getThreats());
        assertEquals(publicView, result);
        assertEquals(publicView.hashCode(), result.hashCode());
        assertEquals(publicView.toString(), result.toString());
        assertEquals(ModJson.stringify(publicView), ModJson.stringify(result));
        var gson = new Gson();
        assertEquals(gson.toJson(publicView), gson.toJson(result));
    }

    private static Object evidence(Object target, String name, ParamTag... tags) throws ReflectiveOperationException {
        var type = target.getClass();
        var field = type.getDeclaredField(name);
        assertTrue(Modifier.isPrivate(field.getModifiers()));
        assertTrue(Modifier.isTransient(field.getModifiers()));
        assertArrayEquals(tags, field.getAnnotation(InfoParam.class).value());
        var suffix = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        assertThrows(NoSuchMethodException.class, () -> type.getMethod("get" + suffix));
        assertThrows(NoSuchMethodException.class, () -> type.getMethod("set" + suffix, field.getType()));
        field.setAccessible(true);
        return field.get(target);
    }
}
