package mcbot.common.result.append;

import static mcbot.common.result.append.enums.AppendPosition.AFTER;
import static mcbot.common.result.append.enums.AppendPosition.AT_FIELD;
import static mcbot.common.result.append.enums.AppendPosition.BEFORE;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.result.append.domain.ResultAppend;
import org.junit.Test;

public class ResultAppendFieldsTest {
    @Data
    private static final class Note implements BasicResult {
        private final String text;
    }

    @Data
    private static final class Survey implements BasicResult {
        private final Integer radius;
        private final List<Note> entities;
    }

    @Data
    private static final class SceneResult implements BasicResult {
        private final NearbyResult nearby;
        private final NearbyResult previous;
    }

    @Data
    private static final class NearbyResult implements BasicResult {
        private final Long sampleTick;
        private final Note origin;
    }

    @Data
    private static final class Field {
        private final String name;
        private final Object value;
    }

    private static ResultAppend at(String id, int index, int priority) {
        return new ResultAppend(new Note(id), "notes", id, AT_FIELD, priority, true, true, index);
    }

    @Test public void theSecondPositionInsertsAnExplanationBetweenRadiusAndEntities() {
        var call = new ResultAppendContext();
        var note = new Note("必填参数 radius 缺失，已采用 12");
        call.append(new ResultAppend(note, "binding", "补值说明", AT_FIELD, 0, false, false, 2));
        var entities = List.of(new Note("one"), new Note("two"));
        var survey = new Survey(12, entities);
        var view = call.complete(survey);
        var fields = List.of(new Field("radius", survey.getRadius()), new Field("entities", survey.getEntities()));
        var display = view.orderedFields(fields, item -> new Field(item.getId(), ((Note) item.getResult()).getText()));
        assertEquals(List.of(new Field("radius", 12), new Field("补值说明", "必填参数 radius 缺失，已采用 12"),
                new Field("entities", entities)), display);
        assertSame(entities, display.get(2).getValue());
        assertSame(survey, view.getResult());
        assertSame(entities, survey.getEntities());
        assertEquals(2, fields.size());
        assertThrows(UnsupportedOperationException.class, display::clear);
        assertEquals(List.of(survey, note), view.ordered());
    }

    @Test public void originalVisibleFieldsIncludingNullAndNestedValuesEachCountOnce() {
        var call = new ResultAppendContext();
        var before = new ResultAppend(new Note("before"), "notes", "before", BEFORE, -5, true, true);
        var after = new ResultAppend(new Note("after"), "notes", "after", AFTER, 50, true, true);
        var first = at("first", 1, 100);
        var middle = at("middle", 3, 20);
        var last = at("last", Integer.MAX_VALUE, 0);
        for (var item : List.of(last, after, middle, before, first)) call.append(item);
        var subject = new Note("subject");
        var view = call.complete(subject);
        var nested = new Survey(null, List.of(new Note("detail")));
        var fields = new ArrayList<>(Arrays.<Object>asList(null, nested, "tail"));
        var display = view.orderedFields(fields, ResultAppend::getId);
        assertEquals(Arrays.asList("before", "first", null, nested, "middle", "tail", "last", "after"), display);
        fields.clear();
        assertSame(nested, display.get(3));
        assertEquals(List.of(before, first, middle, last, after), view.getAppends());
        assertEquals(List.of(before.getResult(), first.getResult(), subject, middle.getResult(),
                last.getResult(), after.getResult()), view.ordered());
    }

    @Test public void anyNestedBasicResultCanBeTheSubjectWithoutWrappingItOrPassingItsOwner() {
        var origin = new Note("origin");
        var nearby = new NearbyResult(124L, origin);
        var previous = new NearbyResult(120L, new Note("earlier"));
        var scene = new SceneResult(nearby, previous);

        var call = new ResultAppendContext();
        var note = at("采样说明", 2, 0);
        call.append(note);
        var view = call.complete(scene.getNearby());
        NearbyResult subject = view.getResult();
        var fields = List.of(new Field("sampleTick", subject.getSampleTick()), new Field("origin", subject.getOrigin()));
        var display = view.orderedFields(fields, item -> new Field(item.getId(), item.getResult()));

        assertEquals(List.of(new Field("sampleTick", 124L), new Field("采样说明", note.getResult()),
                new Field("origin", origin)), display);
        assertSame(nearby, subject);
        assertSame(nearby, scene.getNearby());
        assertSame(origin, scene.getNearby().getOrigin());
        assertSame(previous, scene.getPrevious());
        assertEquals(new SceneResult(new NearbyResult(124L, new Note("origin")),
                new NearbyResult(120L, new Note("earlier"))), scene);
    }

    @Test public void positionsBeyondTheVisibleFieldsShareOneStableSlotInsideTheOuterEdges() {
        var call = new ResultAppendContext();
        call.append(at("far", 99, 0));
        call.append(at("near", 3, 0));
        call.append(at("high", 4, 5));
        call.append(new ResultAppend(new Note("first"), "notes", "first", BEFORE, -1, true, true));
        call.append(new ResultAppend(new Note("last"), "notes", "last", AFTER, 100, true, true));
        var view = call.complete(new Note("root"));
        assertEquals(List.of("first", "high", "far", "near", "last"),
                view.orderedFields(List.of(), ResultAppend::getId));
        assertEquals(List.of("first", "x", "y", "high", "far", "near", "last"),
                view.orderedFields(List.of("x", "y"), ResultAppend::getId));
        assertEquals(List.of("first", "x", "y", "near", "z", "high", "far", "last"),
                view.orderedFields(List.of("x", "y", "z"), ResultAppend::getId));
    }

    @Test public void filteringAndReorderingRespectEachSlotAndItsFixedBarriers() {
        var call = new ResultAppendContext();
        var fixed = new ResultAppend(new Note("fixed"), "notes", "fixed", AT_FIELD, 0, false, false, 2);
        call.append(at("a", 3, 10));
        call.append(at("d", 2, 0));
        call.append(at("e", 2, 5));
        call.append(fixed);
        call.append(at("c", 2, 0));
        call.append(at("b", 2, 0));
        call.append(at("z", 1, 1));
        var view = call.complete(new Note("subject"));
        var fields = List.of("x", "y", "w");
        var sorted = view.orderedFields(null, fields, ResultAppend::getId, item -> !item.getId().equals("c"),
                (a, b) -> {
                    assertTrue(a.isSortable() && b.isSortable());
                    assertEquals(a.getFieldIndex(), b.getFieldIndex());
                    return a.getId().compareTo(b.getId());
                });
        assertEquals(List.of("z", "x", "d", "e", "fixed", "b", "y", "a", "w"), sorted);
        assertEquals(List.of("x", "fixed", "y", "w"), view.orderedFields(null, fields, ResultAppend::getId,
                item -> false, Comparator.comparing(ResultAppend::getId)));
        assertEquals(List.of("z", "x", "e", "d", "fixed", "c", "b", "y", "a", "w"),
                view.orderedFields(fields, ResultAppend::getId));
    }

    @Test public void childFieldsUseOnlyTheirOwnAnchorsAndNeverExpandIntoParentSlots() {
        var call = new ResultAppendContext();
        var child = call.child();
        child.append(at("inside", 2, 0));
        child.append(at("tail", 3, 0));
        var attachment = at("outer", 2, 0);
        call.append(attachment, child);
        call.append(at("next", 3, 0));
        var view = call.complete(new Note("root"));
        assertEquals(List.of("a", "outer", "b", "next", "c"),
                view.orderedFields(List.of("a", "b", "c"), ResultAppend::getId));
        assertEquals(List.of("x", "inside", "y", "tail"),
                view.orderedFields(attachment, List.of("x", "y"), ResultAppend::getId, null, null));
    }

    @Test public void aHiddenContainerKeepsOneSlotForAccessToRequiredDescendants() {
        var call = new ResultAppendContext();
        var child = call.child();
        var detail = child.child();
        detail.append(new ResultAppend(new Note("required"), "notes", "required", BEFORE, 0, false, false));
        var inner = at("inner", 1, 0);
        var outer = at("outer", 2, 0);
        child.append(inner, detail);
        call.append(outer, child);
        call.append(at("optional", 2, 0));
        var view = call.complete(new Note("root"));
        assertEquals(List.of("x", "outer", "y"), view.orderedFields(null, List.of("x", "y"),
                ResultAppend::getId, item -> false, null));
        assertEquals(List.of("inner", "a"), view.orderedFields(outer, List.of("a"),
                ResultAppend::getId, item -> false, null));
        assertEquals(List.of("required", "b"), view.orderedFields(inner, List.of("b"),
                ResultAppend::getId, item -> false, null));
    }

    @Test public void invalidPositionsLeaveCollectorsAndEventKeysAvailableForRetry() {
        var call = new ResultAppendContext();
        var child = call.child();
        child.append(at("detail", 1, 0));
        for (var invalid : List.of(at("id", 0, 0), at("id", -1, 0),
                new ResultAppend(new Note("id"), "notes", "id", AT_FIELD, 0, true, true),
                new ResultAppend(new Note("id"), "notes", "id", BEFORE, 0, true, true, 1),
                new ResultAppend(new Note("id"), "notes", "id", AFTER, 0, true, true, 1))) {
            var error = assertThrows(CommonException.class, () -> call.append(invalid, child));
            assertEquals("common.append.invalid_position", error.getCode());
        }
        var valid = at("id", 1, 0);
        assertTrue(call.append(valid, child));
        assertEquals(List.of("id", "original"),
                call.complete(new Note("root")).orderedFields(List.of("original"), ResultAppend::getId));
    }
}
