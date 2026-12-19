package mcbot.common.result.append;

import static mcbot.common.result.append.enums.AppendPosition.AFTER;
import static mcbot.common.result.append.enums.AppendPosition.BEFORE;
import static org.junit.Assert.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.result.append.enums.AppendStatus;
import org.junit.Test;

public class ResultAppendContextTest {
    @Data
    private static final class Value implements BasicResult {
        private final String text;
    }

    private static ResultAppend event(String id, BasicResult result) {
        return new ResultAppend(result, "source", id, AFTER, 0, false, false);
    }

    private static ResultAppend event(String id) {
        return event(id, new Value(id));
    }

    @Test public void duplicateBranchesMergeNewDescendantsIntoTheFirstOccurrence() {
        var call = new ResultAppendContext();
        var first = call.child();
        var second = call.child();
        var original = event("shared");
        first.append(original);
        var detail = second.child();
        var fixed = event("fixed");
        detail.append(fixed);
        second.append(event("shared", new Value("repeated")), detail);
        var a = event("a");
        var b = event("b");
        assertTrue(call.append(a, first));
        assertTrue(call.append(b, second));
        assertFalse(call.append(fixed));
        var repeated = call.child();
        var extra = event("extra");
        repeated.append(extra);
        assertTrue(call.append(a, repeated));
        var duplicate = call.child();
        duplicate.append(extra);
        assertFalse(call.append(a, duplicate));
        assertThrows(CommonException.class, () -> duplicate.append(event("late")));
        var view = call.complete(new Value("root"));
        assertEquals(List.of(a, b), view.getAppends());
        assertEquals(List.of(original, extra), view.childrenOf(a));
        assertEquals(List.of(fixed), view.childrenOf(original));
        assertTrue(view.childrenOf(b).isEmpty());
        assertEquals(List.of(view.getResult(), a.getResult(), original.getResult(), fixed.getResult(),
                extra.getResult(), b.getResult()), view.ordered());
    }

    @Test public void sourceAndIdFormAPairIndependentOfTheValueOrObjectIdentityOfSiblings() {
        var call = new ResultAppendContext();
        var same = new Value("same");
        var first = event("1", same);
        var anotherOccurrence = event("2", same);
        var anotherSource = new ResultAppend(new Value("same"), "other", "1", AFTER, 0, false, false);
        assertTrue(call.append(first));
        assertFalse(call.append(event("1", new Value("ignored"))));
        assertTrue(call.append(anotherOccurrence));
        assertTrue(call.append(anotherSource));
        var view = call.complete(new Value("same"));
        assertEquals(List.of(first, anotherOccurrence, anotherSource), view.getAppends());
        assertEquals(4, view.ordered().size());
        assertNotSame(same, view.getResult());
        assertEquals(same, view.getResult());
    }

    @Test public void identityCyclesAreRejectedWithoutClosingCollectorsOrReservingKeys() {
        var call = new ResultAppendContext();
        var child = call.child();
        var subject = new Value("same");
        child.append(event("nested", subject));
        assertThrows(CommonException.class, () -> call.append(event("child", subject), child));
        assertTrue(call.append(event("child", new Value("same")), child));
        assertThrows(CommonException.class, () -> child.append(event("late")));
        assertThrows(CommonException.class, () -> call.complete(subject));
        assertThrows(CommonException.class, () -> call.complete(null));
        var equal = new Value("same");
        var view = call.complete(equal);
        assertSame(equal, view.getResult());
        assertSame(subject, view.ordered().get(2));
    }

    @Test public void aCycleIntroducedOnlyByDeduplicationRollsBackTheEntireAttachment() {
        var call = new ResultAppendContext();
        var ancestor = event("ancestor");
        var existing = call.child();
        existing.append(event("shared"));
        call.append(ancestor, existing);
        var pending = call.child();
        var nested = pending.child();
        nested.append(event("nested", ancestor.getResult()));
        pending.append(event("shared"), nested);
        var candidate = event("candidate");
        assertThrows(CommonException.class, () -> call.append(candidate, pending));
        assertTrue(call.append(candidate));
        assertTrue(call.append(event("nested")));
        assertEquals(List.of(new Value("shared"), ancestor.getResult()), pending.fail().ordered());
        assertEquals(4, call.fail().ordered().size());
    }

    @Test public void invalidMetadataAndUnrelatedCollectorsCannotPolluteACall() {
        var call = new ResultAppendContext();
        var other = new ResultAppendContext().child();
        var note = new Value("note");
        assertThrows(CommonException.class, () -> call.append(event("note"), other));
        assertThrows(CommonException.class, () -> call.append(event("note"), call));
        assertThrows(CommonException.class, () -> call.append(null));
        assertThrows(CommonException.class, () -> call.append(event("note", null)));
        assertThrows(CommonException.class, () -> call.append(event("  ")));
        assertThrows(CommonException.class, () -> call.append(
                new ResultAppend(note, "", "note", BEFORE, 1, true, true)));
        assertThrows(CommonException.class, () -> call.append(
                new ResultAppend(note, "source", "note", BEFORE, null, true, true)));
        assertThrows(CommonException.class, () -> call.append(
                new ResultAppend(note, "source", "note", null, 1, true, true)));
        assertTrue(call.append(event("note", note)));
        assertEquals(List.of(note), call.fail().ordered());
    }

    @Test public void failureAndCancellationRetainExplanationsAndRejectLateResults() {
        for (var status : List.of(AppendStatus.FAILED, AppendStatus.CANCELLED)) {
            var call = new ResultAppendContext();
            var pending = call.child();
            var note = event("explanation");
            call.append(note);
            var view = status == AppendStatus.FAILED ? call.fail() : call.cancel();
            assertEquals(status, view.getStatus());
            assertNull(view.getResult());
            assertEquals(List.of(note.getResult()), view.ordered());
            assertThrows(CommonException.class, call::child);
            assertThrows(CommonException.class, () -> call.complete(new Value("late")));
            assertThrows(CommonException.class, () -> call.append(event("late")));
            assertThrows(CommonException.class, () -> pending.append(event("late")));
            assertThrows(CommonException.class, call::cancel);
            assertThrows(CommonException.class, call::fail);
        }
    }

    @Test public void concurrentCallsMayShareTheSameBusinessObjectWithoutSharingEvents() throws Exception {
        var shared = new Value("subject");
        var a = new ResultAppendContext();
        var b = new ResultAppendContext();
        var cancelled = new ResultAppendContext();
        var release = new CompletableFuture<Value>();
        var first = release.thenApplyAsync(a::complete);
        var second = release.thenApplyAsync(b::complete);
        var late = release.thenApplyAsync(subject -> assertThrows(CommonException.class,
                () -> cancelled.append(event("late", subject))));
        assertTrue(a.append(event("id", new Value("first"))));
        assertTrue(b.append(event("id", new Value("second"))));
        var empty = cancelled.cancel();
        release.complete(shared);
        var one = first.get(5, TimeUnit.SECONDS);
        var two = second.get(5, TimeUnit.SECONDS);
        assertSame(shared, one.getResult());
        assertSame(shared, two.getResult());
        assertEquals(List.of(shared, new Value("first")), one.ordered());
        assertEquals(List.of(shared, new Value("second")), two.ordered());
        assertEquals("common.append.closed", late.get(5, TimeUnit.SECONDS).getCode());
        assertTrue(empty.ordered().isEmpty());
        assertThrows(CommonException.class, () -> a.append(event("late")));
        assertThrows(CommonException.class, a::cancel);
    }

    @Test public void racingAppendIsEitherIncludedOrRejected() throws Exception {
        var workers = Executors.newFixedThreadPool(2);
        try {
            var call = new ResultAppendContext();
            var start = new CyclicBarrier(2);
            var event = event("racing");
            var writer = workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                try {
                    return call.append(event);
                } catch (CommonException closed) {
                    assertEquals("common.append.closed", closed.getCode());
                    return false;
                }
            });
            var closer = workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return call.cancel();
            });
            var view = closer.get(5, TimeUnit.SECONDS);
            var accepted = writer.get(5, TimeUnit.SECONDS);
            assertEquals(accepted ? List.of(event) : List.of(), view.getAppends());
        } finally {
            workers.shutdownNow();
        }
    }
}
