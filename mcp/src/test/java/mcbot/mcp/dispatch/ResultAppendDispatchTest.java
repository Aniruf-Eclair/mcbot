package mcbot.mcp.dispatch;

import static mcbot.common.result.append.enums.AppendPosition.AT_FIELD;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.result.append.ResultAppendScope;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.compat.McpArgumentRecovery;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.wire.ModJson;
import org.junit.Test;

public class ResultAppendDispatchTest {

    @Data
    private static final class Note implements BasicResult {
        private final String detailText;
    }

    @Data
    private static final class NearbyResult implements BasicResult {
        private final Long sampleTick;
        private final String origin;
    }

    @Data
    private static final class SceneResult implements BasicResult {
        private final NearbyResult nearby;
        private final NearbyResult previous;
    }

    private static ResultAppend note(String text) {
        return new ResultAppend(new Note(text), "host", "success", AT_FIELD, 0, false, false, 2);
    }

    private static final class FixtureMcpController {
        final SceneResult scene = new SceneResult(new NearbyResult(42L, "here"), new NearbyResult(42L, "here"));
        ResultAppendScope last;
        Map<String, Object> raw;
        CompletableFuture<SceneResult> ticket;

        @McpTool(description = "Inspect")
        SceneResult inspect(boolean explain, ResultAppendScope scope, Map<String, Object> arguments) {
            last = scope;
            raw = arguments;
            if (explain) scope.append(scene.getNearby(), note("adjusted"));
            return scene;
        }

        @McpTool(description = "Extension")
        NearbyResult custom(ResultAppendScope scope, Note input) {
            scope.append(scene.getNearby(), note(input.getDetailText()));
            return scene.getNearby();
        }

        @McpTool(description = "Patched")
        NearbyResult patched(int count, ResultAppendScope scope) {
            scope.append(scene.getNearby(), note(String.valueOf(count)));
            return scene.getNearby();
        }

        @McpTool(description = "Deferred")
        CompletableFuture<SceneResult> deferred(ResultAppendScope scope) {
            last = scope;
            var pending = scope.context();
            pending.append(note("async"));
            return CompletableFuture.supplyAsync(() -> {
                pending.complete(scene.getNearby());
                return scene;
            });
        }

        @McpTool(description = "Worker", thread = ToolThread.WORKER)
        CompletableFuture<SceneResult> worker(ResultAppendScope scope) {
            return deferred(scope);
        }

        @McpTool(description = "Unavailable", thread = ToolThread.WORKER)
        CompletableFuture<SceneResult> unavailable(ResultAppendScope scope) {
            last = scope;
            ticket = new CompletableFuture<>() {
                @Override public SceneResult get(long timeout, TimeUnit unit) throws TimeoutException {
                    throw new TimeoutException();
                }
            };
            return ticket;
        }

        @McpTool(description = "Refuse")
        SceneResult refuse(ResultAppendScope scope) {
            last = scope;
            scope.append(scene, note("private"));
            throw McpException.invalidArgument("refused");
        }

        @McpTool(description = "Cycle")
        SceneResult cycle(ResultAppendScope scope) {
            last = scope;
            scope.append(scene.getNearby(), new ResultAppend(scene, "host", "loop", AT_FIELD, 0, false, false, 1));
            return scene;
        }
    }

    private static final class RecoveringMcpController implements McpArgumentRecovery {
        @Override public void recoverArguments(JsonObject args, BiConsumer<String, String> report) {
            if (!args.has("label")) {
                args.addProperty("label", "default");
                report.accept("label", "MISSING");
            }
        }

        @McpTool(description = "Recover")
        NearbyResult recover(ResultAppendScope scope, String label) {
            var result = new NearbyResult(7L, label);
            scope.append(result, note("recovered"));
            return result;
        }
    }

    private final FixtureMcpController fixture = new FixtureMcpController();
    private int guarded;
    private int workers;
    private JsonObject arguments;
    private final McpToolRegistry registry = new McpToolRegistry(
            List.of(List.of(FixtureMcpController.class, RecoveringMcpController.class)),
            type -> type == FixtureMcpController.class ? fixture : new RecoveringMcpController(),
            (entry, args) -> {
                guarded++;
                arguments = args.deepCopy();
                return entry.invoke(args, ModJson.toMap(args));
            }, new McpToolRegistry.Bindings(List.of(new McpToolRegistry.Extension(Note.class,
                    () -> ModJson.parseObject("""
                            {"type":"object","properties":{"label":{"type":"string"}},"required":["label"]}"""),
                    (args, context, raw) -> new Note(args.get("label").getAsString()))),
                    List.of(new McpToolRegistry.SchemaPatch(FixtureMcpController.class, "patched",
                            schema -> schema.getAsJsonObject("properties").getAsJsonObject("count")
                                    .addProperty("minimum", 1)))));
    private final McpToolDispatcher dispatcher = new McpToolDispatcher(registry, new McpToolDispatcher.Session() {
        @Override public <T> CompletableFuture<T> submit(Supplier<T> op) {
            return CompletableFuture.supplyAsync(op, Runnable::run);
        }

        @Override public Executor worker() {
            return op -> {
                workers++;
                op.run();
            };
        }
    });

    private JsonObject model(String name, Map<String, ?> args) {
        return dispatcher.callModel(new ToolSelection(dispatcher.snapshot(), tool -> true), name, args).result();
    }

    private JsonObject external(String name, Map<String, ?> args) {
        var params = new JsonObject();
        params.add("arguments", ModJson.toTree(args));
        return dispatcher.call(params, name, null).result();
    }

    private static String text(JsonObject reply) {
        return reply.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
    }

    private static String error(JsonObject reply) {
        assertTrue(reply.get("isError").getAsBoolean());
        return reply.getAsJsonObject("_meta").getAsJsonObject("mcbot/error").get("code").getAsString();
    }

    @Test public void modelReplyDecoratesOnlyTheSelectedInstanceWithoutMutatingTheSharedScene() {
        String plain = ModJson.stringify(fixture.scene);
        var reply = model("inspect", Map.of("explain", true));
        assertFalse(reply.has("isError"));
        assertEquals("""
                {"nearby":{"sample_tick":42,"append":{"detail_text":"adjusted"},"origin":"here"},"previous":{"sample_tick":42,"origin":"here"}}""",
                text(reply));
        assertEquals(plain, ModJson.stringify(fixture.scene));
        assertEquals(fixture.scene.getNearby(), fixture.scene.getPrevious());
        var first = fixture.last;
        assertThrows(CommonException.class, () -> first.append(fixture.scene, note("late")));
        assertEquals(plain, text(model("inspect", Map.of("explain", false))));
        assertNotSame(first, fixture.last);
        assertEquals(text(reply), text(external("inspect", Map.of("explain", true))));
        assertEquals(3, guarded);
    }

    @Test public void theHostSlotIsAbsentFromBothSchemasAndRawArgumentsAndCannotBeSuppliedByCallers() {
        var schema = registry.find("inspect").schema().getAsJsonObject("inputSchema");
        assertEquals(Set.of("explain"), schema.getAsJsonObject("properties").keySet());
        assertEquals(ModJson.toTree(List.of("explain")), schema.get("required"));
        assertEquals(schema, ModJson.toTree(dispatcher.snapshot().getTools().get("inspect").getInputSchema()));
        var valid = Map.of("explain", true);
        registry.validateToolArguments("inspect", ModJson.toTree(valid).getAsJsonObject());
        assertFalse(model("inspect", valid).has("isError"));
        assertEquals(valid, fixture.raw);
        assertEquals(ModJson.toTree(valid), arguments);
        var spoof = Map.of("explain", true, "scope", Map.of("closed", false));
        assertEquals(McpException.INVALID_ARGUMENT, error(model("inspect", spoof)));
        assertEquals(McpException.INVALID_ARGUMENT, error(external("inspect", spoof)));
        assertEquals(1, guarded);
    }

    @Test public void tickAndWorkerAwaitAsynchronousCompletionAndRetainTheirGuardPolicies() {
        for (var reply : List.of(model("deferred", Map.of()), model("worker", Map.of()), external("worker", Map.of()))) {
            assertFalse(reply.has("isError"));
            var nearby = ModJson.parseObject(text(reply)).getAsJsonObject("nearby");
            assertEquals("async", nearby.getAsJsonObject("append").get("detail_text").getAsString());
        }
        assertEquals(2, workers);
        assertEquals(2, guarded);
        assertThrows(CommonException.class, fixture.last::context);
    }

    @Test public void hostInjectionCoexistsWithExtensionBindersAndSchemaPatches() {
        var custom = model("custom", Map.of("label", "bound"));
        assertEquals("bound", ModJson.parseObject(text(custom)).getAsJsonObject("append").get("detail_text").getAsString());
        assertEquals(McpException.INVALID_ARGUMENT, error(model("patched", Map.of("count", 0))));
        var valid = model("patched", Map.of("count", 1));
        assertEquals("1", ModJson.parseObject(text(valid)).getAsJsonObject("append").get("detail_text").getAsString());
        assertEquals(2, guarded);
    }

    @Test public void recoveryIssuesAndAttachmentsCoexistWithoutGivingEventIdsControlOfFieldNames() {
        var result = ModJson.parseObject(text(model("recover", Map.of())));
        assertEquals(List.of("sample_tick", "append", "origin", "issues"), List.copyOf(result.keySet()));
        assertEquals("default", result.get("origin").getAsString());
        assertEquals("recovered", result.getAsJsonObject("append").get("detail_text").getAsString());
        assertEquals(ModJson.toTree(List.of(Map.of("field", "label", "reason", "MISSING"))), result.get("issues"));
    }

    @Test public void errorsTimeoutsAndBackReferencesCloseTheInvocationWithoutLeakingContent() {
        var refusal = model("refuse", Map.of());
        assertEquals(McpException.INVALID_ARGUMENT, error(refusal));
        assertEquals("refused", text(refusal));
        assertThrows(CommonException.class, fixture.last::context);
        assertEquals("mcp.server_tick_timeout", error(model("unavailable", Map.of())));
        assertTrue(fixture.ticket.isCancelled());
        assertThrows(CommonException.class, fixture.last::context);
        assertEquals(McpException.INVALID_STATE, error(model("cycle", Map.of())));
        assertThrows(CommonException.class, fixture.last::context);
    }
}
