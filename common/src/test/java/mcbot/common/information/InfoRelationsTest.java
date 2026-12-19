package mcbot.common.information;

import static mcbot.common.information.enums.MethodTag.OBSERVATION;
import static mcbot.common.information.enums.ParamTag.*;
import static mcbot.common.information.enums.RelationKind.*;
import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.annotation.InfoReturn;
import mcbot.common.information.annotation.InfoValue;
import mcbot.common.information.domain.InfoCallParam;
import mcbot.common.information.domain.InfoRule;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import org.junit.Test;

public class InfoRelationsTest {
    private enum Section {
        @InfoValue(MethodTag.VISION) SEEN
    }

    @Data
    @InfoEntity(MethodTag.ENVIRONMENT)
    private static final class Sample implements BasicResult {
        @InfoParam({CURRENT, CONSTRAINT})
        private final Applied applied;
    }

    @Data
    private static final class Applied {
        @InfoParam(value = POSITION, unit = InfoUnit.BLOCK, frame = InfoFrame.WORLD)
        private final Double x;
        @InfoParam(POSITION)
        private final Double z;
    }

    @Data
    private static final class Evidence implements BasicResult {
        @InfoParam(EVIDENCE) @InfoEntity({MethodTag.VISION, MethodTag.ENTITY})
        private final List<String> entities;
        @InfoParam(EVIDENCE) @InfoEntity({MethodTag.VISION, MethodTag.BLOCK})
        private final List<String> blocks;
        @InfoParam(EVIDENCE)
        private final Sample sample;
        @InfoParam(EVIDENCE)
        private final String other;
    }

    private interface Source {
        @InfoMethod(value = {OBSERVATION, MethodTag.ENTITY, MethodTag.BLOCK}, relations = EvidenceLinks.class)
        Evidence evidence(@InfoParam(CATEGORY) @InfoEntity(MethodTag.VISION) Section selection,
                          @InfoParam(SUBJECT) Sample sample, @InfoParam(CATEGORY) Section other);

        @InfoMethod(value = OBSERVATION, relations = Positions.class)
        CompletableFuture<Sample> sample(@InfoParam(POSITION) Double x, @InfoParam(POSITION) Double z);

        @InfoMethod(value = OBSERVATION, relations = Id.class)
        @InfoReturn(REFERENCE)
        String id(@InfoParam(SUBJECT) String subject);

        @InfoMethod(OBSERVATION)
        String unlinked(@InfoParam(SUBJECT) String subject);

        @InfoMethod(value = OBSERVATION, relations = Id.class)
        CompletableFuture<Sample> wrongResult(@InfoParam(SUBJECT) String subject);

        @InfoMethod(value = OBSERVATION, relations = Id.class)
        String untaggedReturn(@InfoParam(SUBJECT) String subject);

        @InfoMethod(value = OBSERVATION, relations = UnknownField.class)
        Sample unknownField(@InfoParam(POSITION) Double x);

        @InfoMethod(value = OBSERVATION, relations = WrongParameter.class)
        Sample wrongIndex(@InfoParam(POSITION) Double z);
    }

    public static final class EvidenceLinks implements InfoRelationProvider<Evidence> {
        @Override public Class<Evidence> resultType() { return Evidence.class; }

        @Override public List<InfoRule<Evidence>> rules() {
            return List.of(new InfoRule<>(0, SELECTS, "entities", (args, result) -> true),
                    new InfoRule<>(0, SELECTS, "blocks", (args, result) -> true),
                    new InfoRule<>(1, SELECTS, "sample", (args, result) -> true),
                    new InfoRule<>(2, SELECTS, "other", (args, result) -> true));
        }
    }

    public static class Positions implements InfoRelationProvider<Sample> {
        @Override public Class<Sample> resultType() { return Sample.class; }

        @Override public List<InfoRule<Sample>> rules() {
            return List.of(
                    new InfoRule<>(0, APPLIES, "applied.x", (args, result) -> args.get(0).equals(result.getApplied().getX())),
                    new InfoRule<>(1, APPLIES, "applied.z", (args, result) -> args.get(1).equals(result.getApplied().getZ())));
        }
    }

    public static final class Id implements InfoRelationProvider<String> {
        @Override public Class<String> resultType() { return String.class; }

        @Override public List<InfoRule<String>> rules() {
            return List.of(new InfoRule<>(0, SELECTS, "", (args, value) -> !value.isBlank()));
        }
    }

    public static final class UnknownField extends Positions {
        @Override public List<InfoRule<Sample>> rules() {
            return List.of(new InfoRule<>(0, APPLIES, "applied.missing", (args, value) -> true));
        }
    }

    public static final class WrongParameter extends Positions {
        @Override public List<InfoRule<Sample>> rules() {
            return List.of(new InfoRule<>(0, APPLIES, "applied.x", (args, value) -> true, "x"));
        }
    }

    @Test public void retainsEntityValueAndMeasurementMetadata() throws Exception {
        assertArrayEquals(new MethodTag[]{MethodTag.ENVIRONMENT}, Sample.class.getAnnotation(InfoEntity.class).value());
        var value = Section.class.getField("SEEN").getAnnotation(InfoValue.class);
        assertArrayEquals(new MethodTag[]{MethodTag.VISION}, value.value());
        var field = Applied.class.getDeclaredField("x").getAnnotation(InfoParam.class);
        assertEquals(InfoUnit.BLOCK, field.unit());
        assertEquals(InfoFrame.WORLD, field.frame());
        assertFalse(field.filterable());
        assertFalse(field.sortable());
    }

    private static Method sample() throws NoSuchMethodException {
        return Source.class.getDeclaredMethod("sample", Double.class, Double.class);
    }

    @Test public void distinguishesEvidenceByDeclaredTopicsWithoutInferringOtherTopics() throws Exception {
        var bound = InfoRelations.bind(Source.class.getDeclaredMethod("evidence", Section.class, Sample.class, Section.class));
        var declared = bound.declarations();
        var sample = new Sample(null);
        var result = new Evidence(List.of(), List.of(), sample, "ok");
        var seen = bound.resolve(new InfoCallParam(new Object[]{Section.SEEN, sample, Section.SEEN}, result));
        assertEquals(declared, seen);
        assertEquals(4, seen.size());
        for (var edge : seen) assertEquals(List.of(EVIDENCE), edge.getOutputTags());
        assertEquals(List.of(MethodTag.VISION), seen.get(0).getInputTopics());
        assertEquals(List.of(MethodTag.VISION, MethodTag.ENTITY), seen.get(0).getOutputTopics());
        assertEquals(List.of(MethodTag.VISION, MethodTag.BLOCK), seen.get(1).getOutputTopics());
        assertEquals(List.of(MethodTag.ENVIRONMENT), seen.get(2).getInputTopics());
        assertEquals(List.of(MethodTag.ENVIRONMENT), seen.get(2).getOutputTopics());
        assertTrue(seen.get(3).getInputTopics().isEmpty());
        assertTrue(seen.get(3).getOutputTopics().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> declared.get(0).getOutputTopics().clear());
        assertThrows(UnsupportedOperationException.class, () -> seen.get(3).getInputTopics().add(OBSERVATION));
    }

    @Test public void separatesSameTagEndpointsAndPreservesEnclosingRoles() throws Exception {
        var bound = InfoRelations.bind(sample());
        var actual = new Sample(new Applied(3., 3.));
        var edges = bound.resolve(new InfoCallParam(new Object[]{3., 3.}, actual));
        assertEquals(bound.declarations(), edges);
        assertEquals(2, edges.size());
        var x = edges.get(0);
        assertEquals(Integer.valueOf(0), x.getInputIndex());
        assertEquals(sample().getParameters()[0].getName(), x.getInputName());
        assertEquals(List.of(POSITION), x.getInputTags());
        assertEquals(APPLIES, x.getKind());
        assertEquals("applied.x", x.getOutputPath());
        assertEquals(List.of(List.of(CURRENT, CONSTRAINT)), x.getOutputParents());
        assertEquals(List.of(POSITION), x.getOutputTags());
        assertEquals(Integer.valueOf(1), edges.get(1).getInputIndex());
        assertEquals("applied.z", edges.get(1).getOutputPath());
        assertThrows(UnsupportedOperationException.class, () -> x.getOutputParents().get(0).clear());
        assertThrows(UnsupportedOperationException.class, edges::clear);
    }

    @Test public void ignoresOmittedValuesAndReevaluatesEachCompletedCall() throws Exception {
        var bound = InfoRelations.bind(sample());
        var explicit = new Object[]{1., 2.};
        var result = new Sample(new Applied(1., 2.));
        var first = bound.resolve(new InfoCallParam(explicit, result));
        assertEquals(List.of(first.get(0)), bound.resolve(new InfoCallParam(new Object[]{1., null}, result)));
        assertEquals(List.of(first.get(1)), bound.resolve(new InfoCallParam(new Object[]{5., 2.}, result)));
        assertEquals(List.of(first.get(1)),
                bound.resolve(new InfoCallParam(explicit, new Sample(new Applied(null, 2.)))));
        assertTrue(bound.resolve(new InfoCallParam(explicit, new Sample(null))).isEmpty());
        assertTrue(bound.resolve(new InfoCallParam(explicit, null)).isEmpty());
        assertEquals(2, first.size());
    }

    @Test public void scalarReturnRequiresAnExplicitLink() throws Exception {
        var call = new InfoCallParam(new Object[]{"input"}, "ref");
        var id = InfoRelations.bind(Source.class.getDeclaredMethod("id", String.class));
        var edge = id.resolve(call).get(0);
        assertEquals(List.of(SUBJECT), edge.getInputTags());
        assertEquals(List.of(REFERENCE), edge.getOutputTags());
        assertEquals("", edge.getOutputPath());
        var unrelated = InfoRelations.bind(Source.class.getDeclaredMethod("unlinked", String.class));
        assertTrue(unrelated.resolve(call).isEmpty());
    }

    @Test public void rejectsStaleOrIncompleteDeclarationsAtBindTime() throws Exception {
        for (Method method : List.of(
                Source.class.getDeclaredMethod("wrongResult", String.class),
                Source.class.getDeclaredMethod("untaggedReturn", String.class),
                Source.class.getDeclaredMethod("unknownField", Double.class),
                Source.class.getDeclaredMethod("wrongIndex", Double.class))) {
            assertEquals("common.information.invalid_rule",
                    assertThrows(CommonException.class, () -> InfoRelations.bind(method)).getCode());
        }
    }

    @Test(timeout = 2000) public void neverWaitsForUnresolvedResultsOrAcceptsMismatchedCalls() throws Exception {
        var bound = InfoRelations.bind(sample());
        var pending = new CompletableFuture<Sample>();
        assertThrows(CommonException.class, () -> bound.resolve(new InfoCallParam(new Object[]{1., 2.}, pending)));
        assertFalse(pending.isDone());
        var sample = new Sample(new Applied(1., 2.));
        assertThrows(CommonException.class, () -> bound.resolve(new InfoCallParam(new Object[]{1.}, sample)));
        assertThrows(CommonException.class, () -> bound.resolve(new InfoCallParam(new Object[]{1., "2"}, sample)));
    }
}
