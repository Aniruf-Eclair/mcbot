package mcbot.common.result.append;

import static mcbot.common.result.append.enums.AppendPosition.AFTER;
import static mcbot.common.result.append.enums.AppendPosition.BEFORE;
import static org.junit.Assert.*;

import java.util.Comparator;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.basic.BasicResult;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.result.append.enums.AppendPosition;
import mcbot.common.result.append.enums.AppendStatus;
import org.junit.Test;

public class ResultAppendManagerTest {
    @Data
    @EqualsAndHashCode(callSuper = true)
    private static final class Outcome extends AnirufResult {
        private final boolean success;
    }

    @Data
    private static final class Note implements BasicResult {
        private final String text;
    }

    // These policies belong to the caller. Neither requires a new type in common.
    private static ResultAppend correction() {
        return new ResultAppend(new Note("必填参数 radius 缺失，已采用 12"), "binding", "missing-radius",
                BEFORE, Integer.MAX_VALUE, false, false);
    }

    private static ResultAppend tip(String id) {
        return new ResultAppend(new Note(id), "tips", id, AFTER, 0, true, true);
    }

    private static ResultAppend item(String id, AppendPosition side, int priority) {
        return new ResultAppend(new Note(id), "notes", id, side, priority, true, true);
    }

    @Test public void aFixedCorrectionCollectedBeforeExecutionLeavesTheTypedOriginalSuccessful() {
        var call = new ResultAppendContext();
        var error = correction();
        call.append(item("warning", BEFORE, 100));
        call.append(error);
        var success = new Outcome(true);
        success.setTimestamp(101L);
        var result = call.complete(success);
        Outcome original = result.getResult();
        assertSame(success, original);
        assertTrue(original.isSuccess());
        assertEquals(Long.valueOf(101), original.getTimestamp());
        assertEquals(AppendStatus.COMPLETED, result.getStatus());
        assertSame(error, result.getAppends().get(0));
        assertEquals(List.of(error.getResult(), new Note("warning"), success), result.ordered());
        assertEquals(List.of(error.getResult(), success), result.ordered(a -> false, null));
    }

    @Test public void prioritiesIncludeBothIntegerExtremesAndTiesRetainCollectionOrderOnEachSide() {
        var call = new ResultAppendContext();
        var last = item("last", AFTER, Integer.MIN_VALUE);
        var second = item("z", BEFORE, Integer.MIN_VALUE);
        var third = item("a", BEFORE, Integer.MIN_VALUE);
        var first = item("first", BEFORE, Integer.MAX_VALUE);
        var fourth = item("fourth", AFTER, Integer.MAX_VALUE);
        var fifth = item("fifth", AFTER, Integer.MAX_VALUE);
        for (var item : List.of(last, second, third, fourth, first, fifth)) call.append(item);
        var subject = new Note("subject");
        var view = call.complete(subject);
        assertEquals(List.of(first, second, third, fourth, fifth, last), view.getAppends());
        assertEquals(List.of(first.getResult(), second.getResult(), third.getResult(), subject,
                fourth.getResult(), fifth.getResult(), last.getResult()), view.ordered());
        assertEquals(view.ordered(), view.ordered(null, (left, right) -> 0));
    }

    @Test public void reorderingCannotCrossSidesOrFixedItemsEvenWhenTheyAreHidden() {
        var call = new ResultAppendContext();
        var barrier = new ResultAppend(new Note("e"), "notes", "e", BEFORE, 0, true, false);
        var movable = new ResultAppend(new Note("f"), "notes", "f", BEFORE, 0, false, true);
        call.append(item("g", BEFORE, 0));
        call.append(movable);
        call.append(barrier);
        call.append(item("d", BEFORE, 0));
        call.append(item("c", BEFORE, 0));
        call.append(tip("b"));
        call.append(tip("a"));
        var subject = new Note("subject");
        var view = call.complete(subject);
        var byId = Comparator.comparing(ResultAppend::getId);
        assertEquals(List.of(new Note("f"), new Note("g"), new Note("e"), new Note("c"),
                new Note("d"), subject, new Note("a"), new Note("b")), view.ordered(null, byId));
        var selected = view.ordered(item -> {
            assertTrue(item.isFilterable());
            return item != barrier;
        }, (a, b) -> {
            assertTrue(a.isSortable() && b.isSortable());
            assertEquals(a.getPosition(), b.getPosition());
            return byId.compare(a, b);
        });
        assertEquals(List.of(new Note("f"), new Note("g"), new Note("c"), new Note("d"),
                subject, new Note("a"), new Note("b")), selected);
        assertEquals(List.of(movable.getResult(), subject), view.ordered(a -> false, null));
        assertThrows(UnsupportedOperationException.class, selected::clear);
        assertEquals(List.of(new Note("g"), new Note("f"), new Note("e"), new Note("d"),
                new Note("c"), subject, new Note("b"), new Note("a")), view.ordered());
    }

    @Test public void nestedRelationsKeepTheirOwnOrderAndVisibilityAndRetainProvenance() {
        var call = new ResultAppendContext();
        var child = call.child();
        var detail = child.child();
        var fixed = correction();
        detail.append(fixed);
        var inner = item("inner", BEFORE, 0);
        var outer = tip("outer");
        var followup = tip("followup");
        child.append(followup);
        child.append(inner, detail);
        call.append(outer, child);
        var subject = new Note("subject");
        var result = call.complete(subject);
        assertEquals(List.of(outer), result.getAppends());
        assertEquals(List.of(inner, followup), result.childrenOf(outer));
        assertSame(fixed, result.childrenOf(inner).get(0));
        assertEquals("binding", result.childrenOf(inner).get(0).getSource());
        assertEquals("missing-radius", result.childrenOf(inner).get(0).getId());
        assertEquals(List.of(subject, fixed.getResult(), inner.getResult(), outer.getResult(),
                followup.getResult()), result.ordered());
        assertEquals(List.of(subject, fixed.getResult()), result.ordered(a -> false, null));
        assertThrows(UnsupportedOperationException.class, result.getAppends()::clear);
        assertThrows(UnsupportedOperationException.class, result.childrenOf(outer)::clear);
        assertThrows(UnsupportedOperationException.class, result.ordered()::clear);
    }
}
