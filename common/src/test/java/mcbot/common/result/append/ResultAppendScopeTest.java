package mcbot.common.result.append;

import static mcbot.common.result.append.enums.AppendPosition.AT_FIELD;
import static mcbot.common.result.append.enums.AppendPosition.BEFORE;
import static org.junit.Assert.*;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.result.append.domain.ResultAppend;
import org.junit.Test;

public class ResultAppendScopeTest {
    @Data
    private static final class SceneResult implements BasicResult {
        private final Value nearby;
        private final Value previous;
    }

    @Data
    private static final class Value implements BasicResult {
        private final String text;
    }

    private static ResultAppend note(String id) {
        return new ResultAppend(new Value(id), "source", id, BEFORE, 0, false, false);
    }

    private static ResultAppend at(String id, BasicResult value, int index) {
        return new ResultAppend(value, "source", id, AT_FIELD, 0, true, true, index);
    }

    private static SceneResult readScene(ResultAppendScope scope) {
        var nearby = new Value("equal");
        scope.append(nearby, at("explanation", new Value("detail"), 2));
        return new SceneResult(nearby, new Value("equal"));
    }

    @Test public void derivedSnapshotKeepsOriginalBranchesAndCannotReopenTheToolCall() {
        var scope = new ResultAppendScope();
        var scene = readScene(scope);
        var collector = scope.context();
        var local = collector.child();
        var child = note("child");
        local.append(child);
        var first = at("first", new Value("one"), 9);
        collector.append(first, local);
        collector.append(at("second", new Value("two"), 6));
        collector.complete(scene);
        var original = scope.freeze();
        var extra = note("extra");
        var copy = original.withAppend(scene, extra);
        assertSame(original.viewOf(scene.getNearby()), copy.viewOf(scene.getNearby()));
        assertNull(copy.viewOf(scene.getPrevious()));
        assertEquals(List.of(child), copy.viewOf(scene).childrenOf(first));
        assertEquals(List.of("extra", "field", "first", "second"),
                copy.viewOf(scene).orderedFields(List.of("field"), ResultAppend::getId));
        assertEquals(2, original.viewOf(scene).getAppends().size());
        assertSame(original, original.withAppend(scene, note("child")));
        assertThrows(CommonException.class, () -> scope.append(scene, extra));
        assertThrows(CommonException.class, () -> original.withAppend(scene, at("loop", scene, 1)));
    }

    @Test public void aProducerMayReturnAnEnclosingObjectWithoutPublishingItOrItsFieldPath() {
        SceneResult scene;
        ResultAppendScope.Snapshot snapshot;
        try (var scope = new ResultAppendScope()) {
            scene = readScene(scope);
            snapshot = scope.freeze();
        }
        assertFalse(snapshot.isEmpty());
        assertEquals(scene.getNearby(), scene.getPrevious());
        assertNull(snapshot.viewOf(scene));
        assertNull(snapshot.viewOf(scene.getPrevious()));
        assertNull(snapshot.viewOf(new Value("equal")));
        var view = snapshot.viewOf(scene.getNearby());
        assertSame(scene.getNearby(), view.getResult());
        assertEquals(List.of("sampleTick", "explanation", "origin"),
                view.orderedFields(List.of("sampleTick", "origin"), ResultAppend::getId));
    }

    @Test public void equalTargetsAndTheirEnclosingResultMayEachReceiveTheSameEventKey() {
        var scope = new ResultAppendScope();
        var scene = new SceneResult(new Value("equal"), new Value("equal"));
        for (BasicResult target : List.of(scene, scene.getNearby(), scene.getPrevious())) {
            assertTrue(scope.append(target, note("shared")));
            assertFalse(scope.append(target, note("shared")));
        }
        var snapshot = scope.freeze();
        assertSame(scene, snapshot.viewOf(scene).getResult());
        assertSame(scene.getNearby(), snapshot.viewOf(scene.getNearby()).getResult());
        assertSame(scene.getPrevious(), snapshot.viewOf(scene.getPrevious()).getResult());
    }

    @Test public void completedContextsMergeWithDirectEventsInPublicationOrderWithoutReplacingChildren() {
        var scope = new ResultAppendScope();
        var pending = scope.context();
        var local = at("b", new Value("local"), 2);
        var detail = pending.child();
        var fixed = note("fixed");
        detail.append(fixed);
        pending.append(local, detail);
        var target = new Value("target");
        var original = at("b", new Value("published first"), 1);
        scope.append(target, original);
        scope.append(target, at("z", new Value("z"), 1));
        var partial = pending.complete(target);
        var another = scope.context();
        another.append(at("a", new Value("a"), 1));
        another.complete(target);
        assertFalse(scope.append(target, note("fixed")));
        var view = scope.freeze().viewOf(target);
        assertSame(original, view.getAppends().get(0));
        assertEquals(List.of(fixed), view.childrenOf(original));
        assertEquals(List.of("b", "z", "a", "field"), view.orderedFields(List.of("field"), ResultAppend::getId));
        assertEquals(List.of("a", "b", "field"), view.orderedFields(null, List.of("field"),
                ResultAppend::getId, item -> !item.getId().equals("z"), Comparator.comparing(ResultAppend::getId)));
        assertEquals(List.of(local), partial.getAppends());
        assertEquals(List.of(fixed), partial.childrenOf(local));
    }

    @Test public void localChildrenAndDirectEventsShareOriginalAnchorsOnlyAtThatOccurrence() {
        var scope = new ResultAppendScope();
        var target = new Value("reused");
        var root = new SceneResult(target, target);
        var parent = scope.context();
        var local = parent.child();
        var first = at("far", new Value("far"), 99);
        var second = at("near", new Value("near"), 3);
        local.append(first);
        local.append(second);
        var attachment = at("attachment", target, 2);
        parent.append(attachment, local);
        var other = at("other", target, 1);
        parent.append(other);
        parent.complete(root);

        var direct = scope.context();
        direct.append(at("direct", new Value("direct"), 4));
        var extra = direct.child();
        extra.append(note("grandchild"));
        direct.append(at("far", new Value("repeat"), 1), extra);
        direct.complete(target);
        var snapshot = scope.freeze();
        var owner = snapshot.viewOf(root);
        var combined = snapshot.viewOf(owner, attachment);
        var fields = List.of("x", "y");
        assertSame(target, combined.getResult());
        assertEquals(List.of("x", "y", "far", "near", "direct"), combined.orderedFields(fields, ResultAppend::getId));
        assertEquals(List.of("grandchild", "x", "y"),
                snapshot.viewOf(combined, first).orderedFields(fields, ResultAppend::getId));
        assertNull(snapshot.viewOf(combined, second));
        assertEquals(List.of("far", "x", "y", "direct"),
                snapshot.viewOf(target).orderedFields(fields, ResultAppend::getId));
        assertSame(snapshot.viewOf(target), snapshot.viewOf(owner, other));
        assertTrue(owner.childrenOf(first).isEmpty());
        assertThrows(UnsupportedOperationException.class, combined.getAppends()::clear);
    }

    @Test public void directSelfReferencesAndInvalidPublicationsDoNotConsumeKeysOrTargets() {
        var scope = new ResultAppendScope();
        var target = new Value("target");
        assertThrows(CommonException.class, () -> scope.append(null, note("missing")));
        assertThrows(CommonException.class, () -> scope.append(target, null));
        assertThrows(CommonException.class, () -> scope.append(target, at("id", target, 1)));
        var pending = scope.context();
        pending.append(at("id", target, 1));
        assertThrows(CommonException.class, () -> pending.complete(target));
        var other = new Value("target");
        pending.complete(other);
        var snapshot = scope.freeze();
        assertNull(snapshot.viewOf(target));
        assertSame(target, snapshot.viewOf(other).getAppends().get(0).getResult());
    }

    @Test public void mergeCyclesRollBackBeforeClosingThePublishingContext() {
        var scope = new ResultAppendScope();
        var target = new Value("target");
        var existing = note("shared");
        scope.append(target, existing);
        var pending = scope.context();
        pending.append(note("new"));
        var child = pending.child();
        child.append(at("cycle", existing.getResult(), 1));
        pending.append(note("shared"), child);
        assertThrows(CommonException.class, () -> pending.complete(target));
        assertEquals(3, pending.fail().ordered().size());
        assertTrue(scope.append(target, note("new")));
        assertTrue(scope.freeze().viewOf(target).childrenOf(existing).isEmpty());
    }

    @Test public void emptyFailedCancelledAndUnfinishedContextsPublishNothingAndCloseTogether() {
        var scope = new ResultAppendScope();
        var target = new Value("target");
        scope.context().complete(target);
        var failed = scope.context();
        failed.append(note("failed"));
        assertEquals(1, failed.fail().ordered().size());
        var cancelled = scope.context();
        cancelled.append(note("cancelled"));
        cancelled.cancel();
        var pending = scope.context();
        var child = pending.child();
        pending.append(note("pending"));
        var snapshot = scope.freeze();
        assertTrue(snapshot.isEmpty());
        assertNull(snapshot.viewOf(target));
        assertThrows(CommonException.class, scope::freeze);
        assertThrows(CommonException.class, scope::context);
        assertThrows(CommonException.class, () -> scope.append(target, note("late")));
        assertThrows(CommonException.class, () -> pending.complete(target));
        assertThrows(CommonException.class, () -> child.append(note("late")));
        scope.close();
        scope.close();
    }

    @Test public void closingAfterAnExceptionAlsoRejectsPendingPublications() {
        var scope = new ResultAppendScope();
        var target = new Value("target");
        var pending = scope.context();
        pending.append(note("pending"));
        assertThrows(CommonException.class, () -> {
            try (scope) {
                scope.append(target, note("ready"));
                throw new CommonException("test.failure", "test");
            }
        });
        assertThrows(CommonException.class, () -> pending.complete(target));
        assertThrows(CommonException.class, scope::freeze);
    }

    @Test public void asynchronousCallsSharingOneObjectCannotSeeEachOthersEvents() throws Exception {
        var first = new ResultAppendScope();
        var second = new ResultAppendScope();
        var cancelled = new ResultAppendScope();
        var pending = first.context();
        pending.append(at("id", new Value("one"), 1));
        var release = new CompletableFuture<Value>();
        var a = release.thenAcceptAsync(pending::complete);
        var b = release.thenAcceptAsync(target -> second.append(target, at("id", new Value("two"), 1)));
        var late = release.thenAcceptAsync(target ->
                assertThrows(CommonException.class, () -> cancelled.append(target, note("id"))));
        cancelled.close();
        var target = new Value("target");
        release.complete(target);
        CompletableFuture.allOf(a, b, late).get(5, TimeUnit.SECONDS);
        assertEquals(List.of(new Value("one"), target), first.freeze().viewOf(target).ordered());
        assertEquals(List.of(new Value("two"), target), second.freeze().viewOf(target).ordered());
    }

    @Test public void aPublicationRacingFreezeIsEitherCompleteOrRejected() throws Exception {
        var scope = new ResultAppendScope();
        var target = new Value("target");
        var ready = note("ready");
        scope.append(target, ready);
        var pending = scope.context();
        var one = note("one");
        var two = note("two");
        pending.append(one);
        pending.append(two);
        var start = new CompletableFuture<Void>();
        var freeze = start.thenApplyAsync(ignored -> scope.freeze());
        var publish = start.thenApplyAsync(ignored -> {
            try {
                pending.complete(target);
                return true;
            } catch (CommonException closed) {
                assertEquals("common.append.closed", closed.getCode());
                return false;
            }
        });
        start.complete(null);
        var accepted = publish.get(5, TimeUnit.SECONDS);
        var snapshot = freeze.get(5, TimeUnit.SECONDS);
        assertEquals(accepted ? List.of(ready, one, two) : List.of(ready), snapshot.viewOf(target).getAppends());
    }
}
