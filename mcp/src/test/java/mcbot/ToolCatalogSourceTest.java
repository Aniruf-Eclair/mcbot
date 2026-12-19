package mcbot;

import io.swagger.v3.oas.annotations.media.Schema;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.mcp.catalog.port.ToolCatalogSource;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.annotation.Skill;
import mcbot.mcp.debug.McpDebug;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.http.McpHttpServer;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.rpc.McpController;
import mcbot.mcp.wire.ModJson;
import org.junit.Test;

import static org.junit.Assert.*;

public class ToolCatalogSourceTest {
    private static ToolSelection all(ToolCatalogSnapshot snapshot) {
        return new ToolSelection(snapshot, tool -> true);
    }

    private int calls;

    private final class FixtureMcpController {
        @Skill(agent = "inspect_agent")
        @McpTool(agentCapability = ToolCapability.EXPERIENCE_LOOKUP, agentExclude = "private_hint")
        String inspect(String operation, @Schema(defaultValue = "default") String privateHint) {
            calls++;
            return operation + "/" + privateHint;
        }

        @McpTool(description = "Context required", agentExclude = "world")
        void contextual(String world, String visible) { calls++; }
    }

    private final class UnlistedMcpController {
        @McpTool(description = "Pending review")
        void pending() { calls++; }
    }

    private final class TaskMcpController {
        @McpTool(description = "Worker", thread = ToolThread.WORKER)
        void worker() { calls++; }
    }

    private final class ChatMcpController {
        @McpTool(description = "Chat")
        void chat() { calls++; }
    }

    private static final class DuplicateMcpController {
        @McpTool(description = "Conflicting provider", agentCapability = ToolCapability.EXPERIENCE_LOOKUP)
        void other() {}
    }

    private static final class Session implements McpToolDispatcher.Session {
        Runnable beforeExecution = () -> {};
        Runnable afterExecution = () -> {};

        @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
            return CompletableFuture.supplyAsync(() -> {
                beforeExecution.run();
                T result = operation.get();
                afterExecution.run();
                return result;
            }, Runnable::run);
        }

        @Override public Executor worker() {
            return task -> {
                beforeExecution.run();
                task.run();
            };
        }
    }

    private final Map<Class<?>, Object> controllers = Map.of(
            FixtureMcpController.class, new FixtureMcpController(),
            ChatMcpController.class, new ChatMcpController(),
            TaskMcpController.class, new TaskMcpController(),
            UnlistedMcpController.class, new UnlistedMcpController(),
            DuplicateMcpController.class, new DuplicateMcpController());
    private final Session session = new Session();

    private McpToolRegistry registry(Class<?>... types) {
        return new McpToolRegistry(List.of(List.of(types)), controllers::get,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), McpToolRegistry.Bindings.NONE,
                getClass().getClassLoader(), Map.of(FixtureMcpController.class, Group.SENSE,
                        ChatMcpController.class, Group.CHAT, TaskMcpController.class, Group.TASK));
    }

    private McpToolDispatcher open() {
        return new McpToolDispatcher(registry(FixtureMcpController.class, ChatMcpController.class,
                TaskMcpController.class, UnlistedMcpController.class), session);
    }

    @Test public void annotationsOnlyDeclareTheJvmCapabilityAndProjection() {
        var agentFields = Arrays.stream(McpTool.class.getDeclaredMethods()).map(method -> method.getName())
                .filter(name -> name.startsWith("agent")).sorted().toList();
        assertEquals(List.of("agentCapability", "agentExclude"), agentFields);
        assertFalse(Arrays.stream(McpTool.Group.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().startsWith("agent")));
        for (var nested : McpTool.class.getDeclaredClasses()) {
            assertNotEquals("AgentVisibility", nested.getSimpleName());
            assertNotEquals("AgentEffect", nested.getSimpleName());
        }
    }

    @Test public void selectionFreezesRegisteredTargetsAndUsesTheRegisteredThreadAndGuard() {
        var registry = registry(FixtureMcpController.class, ChatMcpController.class,
                TaskMcpController.class, UnlistedMcpController.class);
        assertEquals(ToolThread.TICK, registry.find("inspect").meta().thread());
        assertEquals(ToolGuard.COMPANION, registry.find("inspect").meta().guard());
        assertEquals(ToolThread.WORKER, registry.find("worker").meta().thread());
        var dispatcher = new McpToolDispatcher(registry, session);
        var snapshot = dispatcher.snapshot();
        var granted = new HashSet<>(List.of("inspect", "contextual", "chat"));
        var selection = new ToolSelection(snapshot, tool -> granted.contains(tool.getName()));
        granted.add("worker");
        assertSame(snapshot, selection.getSnapshot());
        assertThrows(UnsupportedOperationException.class, selection.getTools()::clear);
        assertEquals(List.of("chat", "contextual", "inspect"),
                selection.getTools().stream().map(tool -> tool.getName()).toList());
        assertFalse(dispatcher.callModel(selection, "inspect", Map.of("operation", "a")).result().has("isError"));
        assertFalse(dispatcher.callModel(selection, "chat", Map.of()).result().has("isError"));
        assertTrue(dispatcher.callModel(selection, "inspect", Map.of("operation", "a",
                "private_hint", "hidden")).result().get("isError").getAsBoolean());
        for (String name : List.of("pending", "worker", "woker")) {
            assertNotNull(registry.resolveMcpCall(name));
            assertThrows(McpException.class, () -> dispatcher.callModel(selection, name, Map.of()));
        }
        assertEquals(2, calls);
        var direct = new ToolSelection(snapshot, tool -> tool.getName().equals("worker"));
        assertFalse(dispatcher.callModel(direct, "worker", Map.of()).result().has("isError"));
        assertEquals(3, calls);
    }

    @Test public void rpcListsFullSchemasAndSkillsWhileJvmKeepsItsOwnProjection() throws Exception {
        var dispatcher = open();
        ToolCatalogSource source = dispatcher;
        var snapshot = source.snapshot();
        var rpc = new McpController(new McpDebug("fixture", System::nanoTime), dispatcher);
        String request = """
                {"jsonrpc":"2.0","id":1,"method":"tools/list"}
                """;
        var listed = rpc.receive(null, request).body().getAsJsonObject("result").getAsJsonArray("tools");
        try (var server = new McpHttpServer(0, rpc, Map.of())) {
            var post = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + "/mcp"))
                    .timeout(Duration.ofSeconds(5)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(request)).build();
            var response = HttpClient.newHttpClient().send(post, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals(listed, ModJson.parseObject(response.body()).getAsJsonObject("result").getAsJsonArray("tools"));
        }
        assertEquals(5, listed.size());
        assertEquals(listed.size(), snapshot.getTools().size());
        for (var item : listed) {
            var wire = item.getAsJsonObject();
            var tool = snapshot.getTools().get(wire.get("name").getAsString());
            assertEquals(tool.getDescription(), wire.get("description").getAsString());
            var schema = wire.getAsJsonObject("inputSchema");
            var projected = (Map<?, ?>) tool.getInputSchema().get("properties");
            if (tool.getName().equals("inspect")) {
                var meta = wire.getAsJsonObject("_meta");
                assertEquals(Set.of("mcbot/skill", "mcbot/skill/agent"), meta.keySet());
                assertEquals("Inspect a block.", tool.getDescription());
                assertEquals(ToolCapability.EXPERIENCE_LOOKUP, tool.getCapability());
                assertEquals(tool.getSkill(), meta.get("mcbot/skill").getAsString());
                assertTrue(tool.getSkill().contains("Full fixture instructions."));
                assertEquals("Model-only instructions.", tool.getAgentSkill().strip());
                assertEquals(tool.getAgentSkill(), meta.get("mcbot/skill/agent").getAsString());
                assertTrue(schema.getAsJsonObject("properties").has("private_hint"));
                assertEquals(Set.of("operation"), projected.keySet());
            } else {
                assertFalse(wire.has("_meta"));
            }
            if (tool.getName().equals("contextual")) {
                assertEquals(2, schema.getAsJsonArray("required").size());
                assertEquals(Set.of("visible"), projected.keySet());
                assertEquals(List.of("visible"), tool.getInputSchema().get("required"));
                assertEquals(Group.SENSE, tool.getContributionGroup());
            }
        }
        assertEquals(snapshot.getTools().values().stream().toList(), all(snapshot).getTools());
        assertNull(snapshot.getTools().get("pending").getContributionGroup());
        assertEquals(Group.CHAT, snapshot.getTools().get("chat").getContributionGroup());
        assertEquals(Group.TASK, snapshot.getTools().get("worker").getContributionGroup());
        var inspect = snapshot.getTools().get("inspect");
        assertEquals(Group.SENSE, inspect.getContributionGroup());
        assertThrows(UnsupportedOperationException.class, snapshot.getTools()::clear);
        var required = (List<?>) snapshot.getTools().get("contextual").getInputSchema().get("required");
        assertThrows(UnsupportedOperationException.class, required::clear);
        var properties = (Map<?, ?>) inspect.getInputSchema().get("properties");
        assertThrows(UnsupportedOperationException.class, properties::clear);
        listed.get(0).getAsJsonObject().remove("inputSchema");
        assertTrue(dispatcher.catalog().get(0).getAsJsonObject().has("inputSchema"));
    }

    @Test public void rejectsDuplicateNamesAndAmbiguousCapabilities() {
        assertThrows(IllegalStateException.class, () -> registry(FixtureMcpController.class, FixtureMcpController.class));
        assertThrows(McpException.class, () -> registry(FixtureMcpController.class, DuplicateMcpController.class));
    }

    @Test public void executionUsesModelPolicyAndOriginalBindingWithoutExposingHiddenArguments() {
        var dispatcher = open();
        var snapshot = dispatcher.snapshot();
        assertThrows(McpException.class, () -> dispatcher.callModel(all(snapshot), "unknown", Map.of()));
        assertFalse(dispatcher.callModel(all(snapshot), "pending", Map.of()).result().has("isError"));
        assertEquals(1, calls);
        assertFalse(dispatcher.callModel(all(snapshot), "chat", Map.of()).result().has("isError"));
        assertEquals(2, calls);
        assertTrue(dispatcher.callModel(all(snapshot), "inspect",
                Map.of("operation", "a", "private_hint", "injected")).result().get("isError").getAsBoolean());
        assertEquals(2, calls);
        var reply = dispatcher.callModel(all(snapshot), "inspect", Map.of("operation", "a"));
        assertEquals("\"a/default\"", reply.result().getAsJsonArray("content").get(0)
                .getAsJsonObject().get("text").getAsString());
        var params = ModJson.parseObject("""
                {"arguments":{"operation":"a","private_hint":"trusted"}}
                """);
        var http = dispatcher.call(params, "inspect", null);
        assertEquals("\"a/trusted\"", http.result().getAsJsonArray("content").get(0)
                .getAsJsonObject().get("text").getAsString());
        assertEquals(4, calls);
    }

    @Test public void reenteringSameWorldOrReplacingRegistryRevokesPreviousSnapshots() {
        var first = open();
        var old = first.snapshot();
        first.close();
        assertThrows(McpException.class, first::snapshot);
        assertThrows(McpException.class, () -> first.callModel(all(old), "inspect", Map.of()));
        var second = open();
        var before = second.snapshot();
        assertNotEquals(old.getEpoch(), before.getEpoch());
        var forged = new ToolCatalogSnapshot(before.getEpoch(), before.getRevision(), Map.copyOf(before.getTools()));
        assertEquals(before, forged);
        assertThrows(McpException.class, () -> second.callModel(all(forged), "inspect", Map.of("operation", "x")));
        var args = Map.of("operation", "inspect");
        assertThrows(McpException.class, () -> second.callModel(all(old), "inspect", args));
        second.refresh(() -> registry(FixtureMcpController.class));
        assertEquals(before.getEpoch(), second.snapshot().getEpoch());
        assertTrue(second.snapshot().getRevision() > before.getRevision());
        assertThrows(McpException.class, () -> second.callModel(all(before), "inspect", args));
        var good = second.snapshot();
        assertThrows(McpException.class, () -> second.refresh(() ->
                registry(FixtureMcpController.class, DuplicateMcpController.class)));
        assertTrue(good.getTools().containsKey("inspect"));
        assertThrows(McpException.class, () -> second.callModel(all(good), "inspect", args));
        assertEquals(0, calls);
    }

    @Test public void queuedTickAndWorkerCallsRecheckAtExecution() {
        for (var name : List.of("inspect", "worker")) {
            var dispatcher = open();
            session.beforeExecution = dispatcher::close;
            assertThrows(McpException.class, () -> dispatcher.callModel(all(dispatcher.snapshot()), name,
                    name.equals("inspect") ? Map.of("operation", "inspect") : Map.of()));
        }
        assertEquals(0, calls);
    }

    @Test public void discardsResultsThatArriveAfterTheWorldCloses() {
        var dispatcher = open();
        session.afterExecution = dispatcher::close;
        assertThrows(McpException.class, () -> dispatcher.callModel(all(dispatcher.snapshot()),
                "inspect", Map.of("operation", "inspect")));
        assertEquals(1, calls);
    }
}
