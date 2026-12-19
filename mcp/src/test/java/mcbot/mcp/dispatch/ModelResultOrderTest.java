package mcbot.mcp.dispatch;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.json.table.query.JsonPage;
import mcbot.common.result.append.ResultAppendScope;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.result.append.enums.AppendPosition;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.compat.McpArgumentRecovery;
import mcbot.mcp.dispatch.port.ModelResultOrder;
import mcbot.mcp.dispatch.port.ModelResultView;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.wire.ModJson;
import org.junit.Test;

public class ModelResultOrderTest {
    @Data private static final class Rows implements BasicResult {
        private final String name;
        @InfoParam(value = ParamTag.EVIDENCE, sortable = true)
        private final List<Rows> sortedRows;
        @InfoParam(ParamTag.EVIDENCE)
        private final List<String> fixed = List.of("left", "right");
        @InfoParam(value = ParamTag.EVIDENCE, sortable = true)
        private final transient List<String> hidden = List.of("never", "sent");
    }

    @Data private static final class Note implements BasicResult {
        private final Object detail;
    }

    @Data private static final class Bare implements BasicResult {
        private final List<String> items = List.of("a", "b", "c");
        private final transient List<String> secret = List.of("private");
    }

    @Data private static final class Report implements BasicResult {
        private final String append = "business";
        @InfoParam(value = ParamTag.EVIDENCE, sortable = true, filterable = true)
        private final List<Note> entries = List.of(new Note("a"), new Note("b"), new Note("c"));
        @InfoParam(value = ParamTag.EVIDENCE, filterable = true)
        private final List<String> omitted = List.of("x", "y", "z");
        @InfoParam(value = ParamTag.EVIDENCE, sortable = true)
        private final List<String> sorted = List.of("one", "two");
        @InfoParam(value = ParamTag.EVIDENCE, filterable = true)
        private final transient List<String> secret = List.of("private");
    }

    private static ResultAppend note(String id, Object detail) {
        return new ResultAppend(new Note(detail), "source", id, AppendPosition.AFTER, 0, false, false);
    }

    private static final class FixtureMcpController implements McpArgumentRecovery {
        final Rows a = new Rows("a", List.of(new Rows("x", null), new Rows("y", null)));
        final Rows result = new Rows("root", List.of(a, new Rows("b", null)));
        final Report report = new Report();
        final Bare bare = new Bare();
        int calls;
        ResultAppendScope lastScope;

        @Override public void recoverArguments(JsonObject args, BiConsumer<String, String> report) {
            if (args.has("count") && !args.has("reference_id")) {
                args.addProperty("reference_id", "default");
                report.accept("reference_id", "MISSING");
            }
        }

        @InfoMethod(MethodTag.OBSERVATION)
        @McpTool(description = "Inspect", agentExclude = "secret")
        CompletableFuture<Rows> inspect(ResultAppendScope scope, String referenceId, int count,
                                         @Schema(defaultValue = "private") String secret) {
            if (count < 0) throw McpException.invalidArgument("negative");
            scope.append(a, new ResultAppend(new Rows("note", null), "test", "note",
                    AppendPosition.AFTER, 0, false, false));
            return CompletableFuture.supplyAsync(() -> result);
        }

        @McpTool(description = "Plain")
        Rows plain() { return result; }

        @McpTool(description = "Bare", agentExclude = "hidden")
        Bare bare(@Schema(defaultValue = "not-public") String hidden) {
            calls++;
            return bare;
        }

        @McpTool(description = "Page")
        JsonPage<String> page() { return new JsonPage<>(bare.items, 3, 1, 3); }

        @InfoMethod(MethodTag.OBSERVATION)
        @McpTool(description = "Report")
        CompletableFuture<Report> report(ResultAppendScope scope) {
            calls++;
            lastScope = scope;
            scope.append(report, note("root", "original"));
            scope.append(report.entries.get(0), note("row", "nested"));
            return CompletableFuture.supplyAsync(() -> report);
        }

        @InfoMethod(MethodTag.OBSERVATION)
        @McpTool(description = "Broken")
        Report broken(ResultAppendScope scope) {
            scope.append(report.entries.get(2), note("cycle", report));
            return report;
        }

        @InfoMethod(MethodTag.OBSERVATION)
        @McpTool(description = "Image", resultFormat = McpTool.ResultFormat.PNG)
        byte[] image() { return new byte[] {1}; }
    }

    private final FixtureMcpController fixture = new FixtureMcpController();
    private final McpToolDispatcher dispatcher = new McpToolDispatcher(
            new McpToolRegistry(List.of(List.of(FixtureMcpController.class)), type -> fixture,
                    (entry, args) -> entry.invoke(args, ModJson.toMap(args)), McpToolRegistry.Bindings.NONE),
            new McpToolDispatcher.Session() {
                @Override public <T> CompletableFuture<T> submit(Supplier<T> op) {
                    return CompletableFuture.supplyAsync(op);
                }
                @Override public Executor worker() { throw new AssertionError(); }
            });
    private final ToolSelection selection = new ToolSelection(dispatcher.snapshot(), tool -> true);
    private final Map<String, ?> args = Map.of("reference_id", "id", "count", 2);

    private JsonObject model(String name, Map<String, ?> input, ModelResultOrder order) {
        return dispatcher.callModel(selection, name, input, resolved -> assertEquals(name, resolved), order).result();
    }

    private static String text(JsonObject reply) {
        assertFalse(reply.toString(), reply.has("isError"));
        return reply.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
    }

    private String project(ModelResultView view) {
        return text(dispatcher.callModelView(selection, "report", Map.of(),
                resolved -> assertEquals("report", resolved), view).result());
    }

    @Test public void hostAloneCanProjectAnUntaggedToolAndUntaggedLists() throws Exception {
        var items = Bare.class.getDeclaredField("items");
        var original = ModJson.stringify(fixture.bare);
        ModelResultView unexpected = (m, i, r, a) -> { throw new AssertionError(); };
        assertEquals(original, text(dispatcher.callModelView(selection, "bare", Map.of(), n -> {}, unexpected).result()));
        assertEquals(original, text(dispatcher.call(new JsonObject(), "bare", null).result()));
        int previous = fixture.calls;
        var projected = dispatcher.callTrustedModelView(selection, "bare", Map.of(),
                name -> assertEquals("bare", name), (method, input, result, append) -> {
                    assertNull(input.apply(0));
                    assertSame(fixture.bare, result);
                    append.accept(note("policy", "summary"));
                    return Map.of(items, List.of(2, 0));
                });
        assertEquals(previous + 1, fixture.calls);
        assertEquals("{\"items\":[\"c\",\"a\"],\"append\":{\"detail\":\"summary\"}}", text(projected.result()));
        assertEquals(original, text(dispatcher.callModel(selection, "bare", Map.of()).result()));
        var page = JsonPage.class.getDeclaredField("items");
        assertEquals("{\"items\":[\"c\",\"a\"],\"total\":3,\"page\":1,\"size\":3}",
                text(dispatcher.callTrustedModelView(selection, "page", Map.of(), n -> {},
                        (m, i, r, a) -> Map.of(page, List.of(2, 0))).result()));
    }

    @Test public void trustedPolicyCannotBypassWireVisibilityOrMakePartialEdits() throws Exception {
        var entries = Report.class.getDeclaredField("entries");
        var sorted = Report.class.getDeclaredField("sorted");
        var hidden = Report.class.getDeclaredField("secret");
        var foreign = Bare.class.getDeclaredField("items");
        var original = project(null);
        ModelResultView remove = (m, i, r, a) -> Map.of(sorted, List.of(1));
        assertEquals(original, project(remove));
        var expected = ModJson.parseObject(original);
        expected.getAsJsonArray("sorted").remove(0);
        assertEquals(expected.toString(), text(dispatcher.callTrustedModelView(selection, "report", Map.of(),
                n -> {}, remove).result()));
        for (var invalid : List.of(Map.of(entries, List.of(2, 0), hidden, List.of(0)),
                Map.of(entries, List.of(2, 0), foreign, List.of(0)),
                Map.of(entries, List.of(0, 0)), Map.of(entries, List.of(0, 3)), Map.of(entries, List.of(2)))) {
            int previous = fixture.calls;
            var result = dispatcher.callTrustedModelView(selection, "report", Map.of(), n -> {}, (m, i, r, a) -> {
                a.accept(note("summary", "invalid"));
                return invalid;
            });
            assertEquals(previous + 1, fixture.calls);
            assertEquals(original, text(result.result()));
        }
        ModelResultView unexpected = (m, i, r, a) -> { throw new AssertionError(); };
        assertTrue(dispatcher.callTrustedModelView(selection, "bare", Map.of("hidden", "x"), n -> {}, unexpected)
                .result().get("isError").getAsBoolean());
        assertTrue(dispatcher.callTrustedModelView(selection, "inspect", Map.of("count", -1), n -> {}, unexpected)
                .result().get("isError").getAsBoolean());
        assertFalse(dispatcher.callTrustedModelView(selection, "image", Map.of(), n -> {}, unexpected)
                .result().has("isError"));
        assertThrows(McpException.class, () -> dispatcher.callTrustedModelView(
                new ToolSelection(dispatcher.snapshot(), t -> false), "bare", Map.of(), n -> fail(), unexpected));
    }

    @Test public void filtersSortsAndAppendsInOneDisplayAfterFreezingTheOriginalScope() throws Exception {
        var entries = Report.class.getDeclaredField("entries");
        var omitted = Report.class.getDeclaredField("omitted");
        var sorted = Report.class.getDeclaredField("sorted");
        var caller = Thread.currentThread();
        var callbacks = new AtomicInteger();
        var original = text(dispatcher.callModel(selection, "report", Map.of()).result());
        var projected = project((method, input, result, append) -> {
            assertSame(caller, Thread.currentThread());
            assertSame(fixture.report, result);
            assertThrows(CommonException.class, () -> fixture.lastScope.append(fixture.report, note("late", "x")));
            callbacks.incrementAndGet();
            append.accept(new ResultAppend(new Note("summary"), "model", "summary",
                    AppendPosition.AT_FIELD, 1, false, false, 2));
            return Map.of(entries, List.of(2, 0), omitted, List.of(1, 2), sorted, List.of(1, 0));
        });
        assertEquals(1, callbacks.get());
        assertEquals(2, fixture.calls);
        assertEquals("""
                {"append":"business","append_2":{"detail":"summary"},"entries":[{"detail":"c"},\
                {"detail":"a","append":{"detail":"nested"}}],"omitted":["y","z"],"sorted":["two","one"],\
                "append_3":{"detail":"original"}}""", projected);
        assertEquals("a", fixture.report.entries.get(0).getDetail());
        assertEquals(3, fixture.report.entries.size());
        assertEquals(original, text(dispatcher.call(new JsonObject(), "report", null).result()));
        assertEquals(original, text(model("report", Map.of(), (method, input, result) -> Map.of(entries, List.of(0)))));
        assertEquals(original, project(null));
        assertTrue(ModJson.parseObject(project((m, i, r, a) -> Map.of(omitted, List.of())))
                .getAsJsonArray("omitted").isEmpty());
        assertTrue(project((m, i, r, a) -> {
            a.accept(note("only", "extra"));
            return Map.of();
        }).contains("\"append_3\":{\"detail\":\"extra\"}"));
    }

    @Test public void invalidProjectionDiscardsEveryEditWithoutRetryingTheTool() throws Exception {
        var entries = Report.class.getDeclaredField("entries");
        var omitted = Report.class.getDeclaredField("omitted");
        var sorted = Report.class.getDeclaredField("sorted");
        var hidden = Report.class.getDeclaredField("secret");
        var other = Rows.class.getDeclaredField("sortedRows");
        var original = project(null);
        var valid = Map.of(entries, List.of(2, 0));
        for (var invalid : List.of(Map.of(entries, List.of(0, 0)), Map.of(entries, List.of(-1, 1)),
                Map.of(entries, List.of(0, 3)), Map.of(entries, List.of(1, 2)), // hides an attached note
                Map.of(entries, List.of(0), sorted, List.of(1)),
                Map.of(entries, List.of(0), omitted, List.of(2, 0)), Map.of(hidden, List.of(0)),
                Map.of(other, List.of(0)))) {
            int before = fixture.calls;
            assertEquals(original, project((method, input, result, append) -> {
                append.accept(note("model", "hidden"));
                return invalid;
            }));
            assertEquals(before + 1, fixture.calls);
        }
        for (var invalid : List.of(note("root", "duplicate"), note("cycle", fixture.report),
                note("invalid", Double.NaN), note("", "blank id"))) {
            assertEquals(original, project((method, input, result, append) -> {
                append.accept(invalid);
                return valid;
            }));
        }
        assertEquals(original, project((method, input, result, append) -> {
            append.accept(note("one", "extra"));
            append.accept(note("two", "extra"));
            return valid;
        }));
        assertEquals(original, project((method, input, result, append) -> {
            append.accept(note("one", "extra"));
            throw new IllegalStateException("rejected");
        }));
    }

    @Test public void modelViewsRespectTheSameAdmissionAndCorrectionRules() throws Exception {
        var field = Rows.class.getDeclaredField("sortedRows");
        ModelResultView unexpected = (method, input, result, append) -> { throw new AssertionError(); };
        for (String name : List.of("plain", "image"))
            assertFalse(dispatcher.callModelView(selection, name, Map.of(), ignored -> {}, unexpected).result().has("isError"));
        for (var arguments : List.of(Map.of("count", -1), Map.of("count", 2, "secret", "x")))
            assertTrue(dispatcher.callModelView(selection, "inspect", arguments, ignored -> {}, unexpected)
                    .result().get("isError").getAsBoolean());
        var projected = dispatcher.callModelView(selection, "inspect", Map.of("count", 2), ignored -> {},
                (method, input, result, append) -> {
                    assertNull(input.apply(1));
                    append.accept(note("test", "display"));
                    return Map.of(field, List.of(1, 0));
                });
        var json = ModJson.parseObject(text(projected.result()));
        assertEquals("MISSING", json.getAsJsonArray("issues").get(0).getAsJsonObject().get("reason").getAsString());
        assertEquals("display", json.getAsJsonObject("append").get("detail").getAsString());
        assertThrows(McpException.class, () -> dispatcher.callModelView(new ToolSelection(dispatcher.snapshot(), t -> false),
                "report", Map.of(), ignored -> fail(), unexpected));
        var entries = Report.class.getDeclaredField("entries");
        var broken = dispatcher.callModelView(selection, "broken", Map.of(), ignored -> {},
                (method, input, result, append) -> Map.of(entries, List.of(0)));
        assertTrue(broken.result().get("isError").getAsBoolean());
        dispatcher.close();
        assertThrows(McpException.class, () -> dispatcher.callModelView(selection, "report", Map.of(), ignored -> fail(),
                unexpected));
    }

    @Test public void reordersOnlyRootRowsOnTheCallingThreadAndLeavesAttachmentsOnTheirOwners() throws Exception {
        var field = Rows.class.getDeclaredField("sortedRows");
        var caller = Thread.currentThread();
        var plain = text(dispatcher.callModel(selection, "inspect", args).result());
        var output = text(model("inspect", args, (method, input, result) -> {
            assertSame(caller, Thread.currentThread());
            assertSame(fixture.result, result);
            assertEquals("inspect", method.getName());
            assertEquals("id", input.apply(1));
            for (int index : List.of(-1, 0, 2, 3, 4)) assertNull(input.apply(index));
            return Map.of(field, List.of(1, 0));
        }));
        var expected = ModJson.parseObject(plain);
        var rows = expected.getAsJsonArray("sorted_rows");
        rows.add(rows.remove(0));
        assertEquals(expected.toString(), output);
        assertTrue(rows.get(1).getAsJsonObject().has("append"));
        assertSame(fixture.a, fixture.result.sortedRows.get(0));
        var external = ModJson.toTree(Map.of("arguments", args)).getAsJsonObject();
        assertEquals(plain, text(dispatcher.call(external, "inspect", null).result()));
    }

    @Test public void recoveredDefaultsAreNotExplicitAndCorrectionsAreStillPresent() throws Exception {
        var field = Rows.class.getDeclaredField("sortedRows");
        var output = ModJson.parseObject(text(model("inspect", Map.of("count", 2), (method, input, result) -> {
            assertNull(input.apply(1));
            return Map.of(field, List.of(1, 0));
        })));
        assertEquals("b", output.getAsJsonArray("sorted_rows").get(0).getAsJsonObject().get("name").getAsString());
        assertEquals("MISSING", output.getAsJsonArray("issues").get(0).getAsJsonObject().get("reason").getAsString());
    }

    @Test public void invalidOrThrowingOrderingFallsBackWithoutPartialChanges() throws Exception {
        var field = Rows.class.getDeclaredField("sortedRows");
        var plain = text(dispatcher.callModel(selection, "inspect", args).result());
        for (var indices : List.of(List.of(1), List.of(1, 1), List.of(1, -1), List.of(0, 2))) {
            assertEquals(plain, text(model("inspect", args, (method, input, result) -> Map.of(field, indices))));
        }
        for (var other : List.of(Rows.class.getDeclaredField("fixed"), Rows.class.getDeclaredField("hidden"),
                FixtureMcpController.class.getDeclaredField("a"))) {
            assertEquals(plain, text(model("inspect", args,
                    (method, input, result) -> Map.of(field, List.of(1, 0), other, List.of(1, 0)))));
        }
        assertEquals(plain, text(model("inspect", args, (method, input, result) -> {
            throw new IllegalStateException("private detail");
        })));
    }

    @Test public void skipsUnannotatedResultsImagesFailuresAndUnauthorizedArguments() {
        ModelResultOrder unexpected = (method, input, result) -> { throw new AssertionError(); };
        assertEquals(ModJson.stringify(fixture.result), text(model("plain", Map.of(), unexpected)));
        assertFalse(model("image", Map.of(), unexpected).has("isError"));
        assertTrue(model("inspect", Map.of("count", -1), unexpected).get("isError").getAsBoolean());
        assertTrue(model("inspect", Map.of("count", 1, "secret", "x"), unexpected).get("isError").getAsBoolean());
    }
}
