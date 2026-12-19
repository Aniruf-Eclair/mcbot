package mcbot.aniruf.perception;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import mcbot.agent.memory.MemoryImpressions;
import mcbot.agent.memory.enums.UsageMode;
import mcbot.agent.memory.enums.EvidenceAvailability;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Supplier;
import mcbot.agent.integration.chat.AgentChat;
import mcbot.agent.integration.workspace.AgentWorkspace;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.integration.lifecycle.AgentServerBootstrap;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.agent.tool.ToolCatalog;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.server.ServerChatOutput;
import mcbot.platform.api.server.ServerEventListener;
import mcbot.platform.api.server.ServerEvents;
import mcbot.platform.api.server.event.PlayerJoined;
import mcbot.platform.api.server.event.PlayerPublicChat;
import mcbot.platform.api.server.event.ServerStopping;
import mcbot.platform.console.ConsoleMcpWiring;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Real chat policy and provider round trip over the perception module's simulated world. */
public class PerceptionAgentTest extends ObservationFixture {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final String TOOL = "perception";
    private long frame = 10;
    private final LinkedBlockingQueue<Runnable> serverTasks = new LinkedBlockingQueue<>();
    private final McpToolDispatcher.Session session = new McpToolDispatcher.Session() {
        @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
            return CompletableFuture.supplyAsync(operation, serverTasks::add);
        }
        @Override public Executor worker() { throw new AssertionError("Expected a tick submission"); }
    };

    private McpToolDispatcher dispatcher() {
        var controller = new PerceptionMcpController(queue, queries);
        var registry = ConsoleMcpWiring.agentRegistry(command -> { throw new AssertionError(); },
                getClass().getClassLoader(), type -> type == PerceptionMcpController.class ? controller : null);
        var dispatcher = new McpToolDispatcher(registry, session);
        var snapshot = dispatcher.snapshot();
        assertEquals(Set.of(TOOL, "run_command"), snapshot.getTools().keySet());
        assertEquals(List.of(snapshot.getTools().get(TOOL)), ToolCatalog.modelTools(snapshot, ToolCatalog.PUBLIC_CHAT));
        return dispatcher;
    }

    @Test public void readOnlyPerceptionRefusesTurnsBeforeServerSubmission() {
        try (var dispatcher = dispatcher()) {
            var read = ToolCatalog.select(dispatcher.snapshot(), ToolCatalog.PUBLIC_OBSERVATION);
            assertEquals(1, read.getTools().size());
            assertFalse(read.getTools().get(0).getInputSchema().toString().contains("look_at"));
            assertFalse(read.getTools().get(0).getSkill().contains("look_at"));
            for (var field : List.of("look_at", "lookAt")) {
                var reply = dispatcher.callModel(read, TOOL,
                        Map.of("sections", List.of("visible"), field, Map.of("yaw", 90))).result();
                assertTrue(reply.get("isError").getAsBoolean());
                assertTrue(serverTasks.isEmpty());
            }
            assertTrue(dispatcher.snapshot().getTools().get(TOOL).getInputSchema().toString().contains("look_at"));
        }
    }

    @Test public void publicChatSendsRecoveredFactsAndInvalidArgumentSeparatelyToTheProvider() throws Exception {
        exercise(false);
    }

    @Test public void activatingSkillBeforeObservationReturnsInstructionsWithoutAnAction() throws Exception {
        exercise(true);
    }

    private void exercise(boolean activateFirst) throws Exception {
        var inbox = new LinkedBlockingQueue<HttpExchange>();
        var notices = new LinkedBlockingQueue<String>();
        var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", inbox::add);
        provider.start();
        var events = new ServerEvents() {
            ServerEventListener listener;
            public void add(ServerEventListener value) { listener = value; }
            public void remove(ServerEventListener value) { listener = null; }
        };
        try (var dispatcher = dispatcher()) {
            var catalog = temporary.newFolder("catalog").toPath();
            var url = "http://127.0.0.1:" + provider.getAddress().getPort();
            var slot = AgentCatalogDocuments.slot("test-only", url, "qwen-test", false, false);
            new AgentCatalogMapper(catalog).save(AgentCatalogDocuments.of(
                    AgentProvider.BAILIAN.id(), Map.of(AgentProvider.BAILIAN, slot), false, true, 0L));
            var root = temporary.newFolder("world").toPath();
            new AgentServerBootstrap().install(events, () -> AgentWorkspace.openWorld(catalog, root, dispatcher),
                    owner -> new AgentChat(owner, serverTasks::add,
                    new ServerChatOutput() {
                        public void companion(String text) { fail("Unexpected speech"); }
                        public void system(String text) { notices.add(text); }
                    }, null, null, null));
            var player = new PlayerRef(ref(4));
            events.listener.onServerEvent(new PlayerJoined(player));
            events.listener.onServerEvent(new PlayerPublicChat(player, "Alice", "看看周围"));
            try (var first = nextRequest(inbox)) {
                var request = ModJson.parseObject(new String(first.getRequestBody().readAllBytes(), UTF_8));
                assertEquals(4, request.getAsJsonArray("tools").size());
                var reader = request.getAsJsonArray("tools").get(3).getAsJsonObject().getAsJsonObject("function");
                assertEquals("activate_skill", reader.get("name").getAsString());
                assertEquals(ModJson.toTree(List.of(TOOL)), reader.getAsJsonObject("parameters")
                        .getAsJsonObject("properties").getAsJsonObject("name").get("enum"));
                assertFalse(request.toString().contains("## 合法示例"));
                var tool = request.getAsJsonArray("tools").get(0).getAsJsonObject().getAsJsonObject("function");
                assertEquals(TOOL, tool.get("name").getAsString());
                var schema = tool.getAsJsonObject("parameters");
                assertEquals(Set.of("sections", "radius", "direction", "x", "y", "z", "look_at"),
                        schema.getAsJsonObject("properties").keySet());
                assertEquals(Set.of("yaw", "pitch", "x", "y", "z", "reference_id"),
                        schema.getAsJsonObject("properties").getAsJsonObject("look_at").getAsJsonObject("properties").keySet());
                assertEquals(ModJson.toTree(List.of("sections")), schema.get("required"));
                if (activateFirst) {
                    byte[] read = """
                            {"choices":[{"message":{"tool_calls":[{"id":"read","function":{
                              "name":"activate_skill","arguments":{"name":"perception"}}}]}}]}""".getBytes(UTF_8);
                    first.sendResponseHeaders(200, read.length);
                    first.getResponseBody().write(read);
                } else {
                    observe(first);
                }
            }
            if (activateFirst) {
                try (var read = nextRequest(inbox)) {
                    var request = ModJson.parseObject(new String(read.getRequestBody().readAllBytes(), UTF_8));
                    var messages = request.getAsJsonArray("messages");
                    String system = messages.get(0).getAsJsonObject().get("content").getAsString();
                    assertTrue(system.contains(dispatcher.snapshot().getTools().get(TOOL).getSkill()));
                    assertFalse(system.contains("\naction_results"));
                    assertEquals("read", messages.get(3).getAsJsonObject().get("tool_call_id").getAsString());
                    assertEquals(3, request.getAsJsonArray("tools").size());
                    assertEquals(0, lookups);
                    observe(read);
                }
            }
            try (var next = nextRequest(inbox)) {
                var messages = ModJson.parseObject(new String(next.getRequestBody().readAllBytes(), UTF_8))
                        .getAsJsonArray("messages");
                String system = messages.get(0).getAsJsonObject().get("content").getAsString();
                String skill = dispatcher.snapshot().getTools().get(TOOL).getSkill();
                assertTrue(system.contains(skill));
                assertEquals(system.indexOf(skill), system.lastIndexOf(skill));
                assertFalse(system.contains("move_to"));
                assertFalse(system.contains("activate_skill success"));
                var good = messages.get(messages.size() - 2).getAsJsonObject();
                assertEquals("default", good.get("tool_call_id").getAsString());
                var facts = ModJson.parseObject(good.get("content").getAsString());
                assertIssue(facts, "sections", "MISSING");
                var applied = facts.getAsJsonObject("applied");
                assertEquals(ModJson.toTree(List.of("body", "nearby", "visible")), applied.get("sections"));
                assertEquals(12, applied.get("radius").getAsDouble(), 0);
                assertTrue(facts.has("body") && !facts.getAsJsonArray("nearby").isEmpty());
                assertFalse(facts.getAsJsonArray("visible_entities").isEmpty());
                var bad = messages.get(messages.size() - 1).getAsJsonObject();
                assertEquals("bad", bad.get("tool_call_id").getAsString());
                assertEquals("[tool_error] " + PublicToolIssue.INVALID_ARGUMENTS.getNotice(),
                        bad.get("content").getAsString());
                assertEquals(1, lookups);
                byte[] reply = """
                        {"choices":[{"message":{"content":"<silence/>"}}]}""".getBytes(UTF_8);
                next.sendResponseHeaders(200, reply.length);
                next.getResponseBody().write(reply);
            }
            var delivery = serverTasks.poll(5, SECONDS);
            assertNotNull(delivery);
            delivery.run();
            assertTrue(notices.remove().contains(PublicToolIssue.INVALID_ARGUMENTS.getNotice()));
            assertTrue(inbox.isEmpty() && serverTasks.isEmpty());
            var stored = Files.readString(root.resolve("context/memory-impressions.json"));
            var cues = MemoryImpressions.decodeIndex(stored);
            assertFalse(cues.isEmpty());
            for (var cue : cues) {
                assertTrue(MemoryImpressions.valid(cue));
                assertEquals(UsageMode.REQUIRES_VERIFICATION, cue.getUsageMode());
                assertEquals(EvidenceAvailability.IDENTITY_ONLY, cue.getEvidenceAvailability());
                var source = cue.getSources().get(0).getObservation();
                assertNotNull(source.getSourceRef());
                assertNull(source.getInformationKey());
                assertTrue(source.getSampleId().startsWith("local:visual:"));
                assertEquals("location", cue.getContentKind());
            }
            assertFalse(stored.contains("reference_id"));
            assertFalse(stored.contains("看看周围"));
        } finally {
            if (events.listener != null) events.listener.onServerEvent(new ServerStopping());
            provider.stop(0);
        }
    }

    private static void observe(HttpExchange exchange) throws Exception {
        byte[] response = """
                {"choices":[{"message":{"tool_calls":[
                  {"id":"default","function":{"name":"perception","arguments":{}}},
                  {"id":"bad","function":{"name":"perception","arguments":{"sections":["unknown"]}}}
                ]}}]}""".getBytes(UTF_8);
        exchange.sendResponseHeaders(200, response.length);
        exchange.getResponseBody().write(response);
    }

    private HttpExchange nextRequest(LinkedBlockingQueue<HttpExchange> inbox) throws Exception {
        long deadline = System.nanoTime() + SECONDS.toNanos(5);
        while (inbox.isEmpty() && System.nanoTime() < deadline) {
            var task = serverTasks.poll(1, MILLISECONDS);
            if (task != null) task.run();
            queue.tick(frame++);
        }
        return inbox.remove();
    }

    private static void assertIssue(JsonObject result, String field, String reason) {
        assertTrue(result.toString(), result.getAsJsonArray("issues")
                .contains(ModJson.toTree(Map.of("field", field, "reason", reason))));
    }
}
