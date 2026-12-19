package mcbot.mcp.wire;

import static mcbot.common.result.append.enums.AppendPosition.AFTER;
import static mcbot.common.result.append.enums.AppendPosition.AT_FIELD;
import static mcbot.common.result.append.enums.AppendPosition.BEFORE;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.basic.BasicResult;
import mcbot.common.result.append.ResultAppendScope;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.mcp.exception.McpException;
import org.junit.Test;

public class ResultAppendJsonTest {
    @Data
    private static final class Note implements BasicResult {
        private final String text;
    }

    // Exercise existing protocol rules for inherited, flattened, explicit-null and omitted fields.
    @Data
    private static class Base implements BasicResult {
        private final String inheritedValue = "base";
    }

    @Data
    private static final class HandsView implements BasicResult {
        private final String main;
        private final String off;
        private final String optional;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    private static final class ObservationView extends Base {
        private final HandsView state;
        private final String append;
        private final String append_2;
    }

    @Test public void flattenedAttachmentsCannotOverwriteLaterBusinessNamesAndEmptyViewsStayCompatible() {
        var state = new HandsView(null, "visible", null);
        var view = new ObservationView(state, "original", "also original");
        var plain = """
                {"inherited_value":"base","main":null,"off":"visible","append":"original","append_2":"also original"}""";
        assertEquals(plain, ModJson.stringify(view));
        assertEquals(plain, ModJson.toTree(view, new ResultAppendScope().freeze()).toString());
        var scope = new ResultAppendScope();
        scope.append(state, new ResultAppend(new Note("between"), "tool", "origin", AT_FIELD, 0, false, false, 2));
        scope.append(view, new ResultAppend(new Note("first"), "tool", "issues", BEFORE, 0, false, false));
        var wire = ModJson.toTree(view, scope.freeze()).getAsJsonObject();
        assertEquals(List.of("append_3", "inherited_value", "main", "append_4", "off", "append", "append_2"),
                List.copyOf(wire.keySet()));
        assertEquals("first", wire.getAsJsonObject("append_3").get("text").getAsString());
        assertEquals("between", wire.getAsJsonObject("append_4").get("text").getAsString());
        assertTrue(wire.get("main").isJsonNull());
        assertEquals("original", wire.get("append").getAsString());
        assertEquals("also original", wire.get("append_2").getAsString());
        assertEquals(plain, ModJson.stringify(view));
    }

    @Test public void repeatedObjectsInMapsAndListsMergeLocalChildrenOnlyAtTheirOwnOccurrence() {
        var root = new Note("root");
        var reused = new Note("reused");
        var scope = new ResultAppendScope();
        var context = scope.context();
        var local = context.child();
        local.append(new ResultAppend(new Note("local"), "local", "id", BEFORE, 0, false, false));
        context.append(new ResultAppend(reused, "local", "outer", AFTER, 0, false, false), local);
        context.complete(root);
        scope.append(reused, new ResultAppend(new Note("direct"), "direct", "id", AFTER, 0, false, false));
        var tree = ModJson.toTree(Map.of("items", List.of(root, reused, root)), scope.freeze());
        var items = tree.getAsJsonObject().getAsJsonArray("items");
        assertEquals(items.get(0), items.get(2));
        assertEquals("""
                {"text":"root","append":{"append":{"text":"local"},"text":"reused","append_2":{"text":"direct"}}}""",
                items.get(0).toString());
        assertEquals("""
                {"text":"reused","append":{"text":"direct"}}""", items.get(1).toString());
    }

    @Data
    private static final class Link implements BasicResult {
        private BasicResult child;
    }

    @Test public void rawDtoAndCrossTargetCyclesProduceControlledFailures() {
        var link = new Link();
        link.setChild(link);
        var empty = new ResultAppendScope().freeze();
        assertThrows(McpException.class, () -> ModJson.toTree(link, empty));
        var a = new Note("a");
        var b = new Note("b");
        var scope = new ResultAppendScope();
        scope.append(a, new ResultAppend(b, "tool", "b", AFTER, 0, false, false));
        scope.append(b, new ResultAppend(a, "tool", "a", AFTER, 0, false, false));
        var snapshot = scope.freeze();
        var failure = assertThrows(McpException.class, () -> ModJson.toTree(a, snapshot));
        assertEquals(McpException.INVALID_STATE, failure.getCode());
    }
}
