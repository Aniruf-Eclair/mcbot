package mcbot.platform.console;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import mcbot.McpToolContributions;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.common.contrib.ToolContributionIndex;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.debug.McpDebug;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.rpc.McpController;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.domain.ConsoleMessageParam;
import mcbot.platform.console.mcp.ConsoleCommandMcpController;
import mcbot.platform.console.mcp.ConsoleMessageMcpController;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Verify the console adapters' shared index, explicit command grants and receipts. */
public class ConsoleMcpContributionsTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private static ToolSelection commandsOnly(ToolCatalogSnapshot snapshot) {
        return new ToolSelection(snapshot, tool -> tool.getCapability() == ToolCapability.COMMAND);
    }

    private final List<String> commands = new ArrayList<>();
    private final McpToolDispatcher.Session session = new McpToolDispatcher.Session() {
        @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
            return CompletableFuture.supplyAsync(operation, Runnable::run);
        }
        @Override public Executor worker() { return Runnable::run; }
    };
    private final ConsoleCommands stub = new ConsoleCommands() {
        @Override public ConsoleCommandResult run(ConsoleCommandParam param) {
            commands.add(param.getCommand());
            return ConsoleCommandResult.ok(List.of("stub"), true);
        }
        @Override public ConsoleCommandResult log(ConsoleMessageParam param) {
            throw new AssertionError("Unexpected log");
        }
        @Override public ConsoleCommandResult warn(ConsoleMessageParam param) {
            throw new AssertionError("Unexpected warning");
        }
        @Override public ConsoleCommandResult error(ConsoleMessageParam param) {
            throw new AssertionError("Unexpected error");
        }
    };

    @Test
    public void agentAndAdminHaveIndependentSourcesCatalogsAndLifetimes() {
        var loader = getClass().getClassLoader();
        var playerCommands = new ArrayList<String>();
        var registry = ConsoleMcpWiring.agentRegistry(param -> {
            playerCommands.add(param.getCommand());
            return ConsoleCommandResult.fail("denied");
        }, loader, type -> null);
        var disabled = ConsoleMcpWiring.agentRegistry(null, loader, type -> null);
        assertTrue(disabled.entries().isEmpty());
        try (var admin = new McpToolDispatcher(ConsoleMcpWiring.worldRegistry(stub, loader), session);
             var agent = new McpToolDispatcher(registry, session)) {
            var snapshot = agent.snapshot();
            assertEquals(List.of("run_command"), List.copyOf(snapshot.getTools().keySet()));
            assertTrue(snapshot.getTools().get("run_command").getDescription().contains("普通玩家"));
            var args = Map.of("command", "tp @s 1 2 3");
            var reply = agent.callModel(commandsOnly(snapshot), "run_commnad", args);
            var text = reply.result().getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
            assertFalse(ModJson.parseObject(text).get("success").getAsBoolean());
            for (String key : List.of("source", "player", "permission")) {
                assertTrue(agent.callModel(commandsOnly(snapshot), "run_command",
                        Map.of("param", Map.of("command", "list", key, "server")))
                        .result().get("isError").getAsBoolean());
            }
            assertThrows(McpException.class, () -> agent.callModel(commandsOnly(admin.snapshot()),
                    "run_command", args));
            assertEquals(List.of("tp @s 1 2 3"), playerCommands);
            assertTrue(commands.isEmpty());
            agent.close();
            assertThrows(McpException.class, () -> agent.callModel(commandsOnly(snapshot),
                    "run_command", args));
            assertFalse(external(admin, "run_command", args).has("isError"));
            assertEquals(List.of("tp @s 1 2 3"), commands);
        }
    }

    @Test
    public void worldCatalogWorksWithConsoleDisabledAndNoListener() {
        var registry = ConsoleMcpWiring.worldRegistry(null, getClass().getClassLoader());
        var dispatcher = new McpToolDispatcher(registry, null);
        assertNull(registry.find("run_command"));
        assertTrue(registry.entries().isEmpty());
        assertEquals(0, dispatcher.catalog().size());
        assertTrue(dispatcher.snapshot().getTools().isEmpty());
        assertThrows(McpException.class, () -> dispatcher.callModel(commandsOnly(dispatcher.snapshot()),
                "run_command", Map.of("param", Map.of("command", "list"))));
    }

    @Test
    public void externalConsoleListsFourToolsAndCommandGrantSelectsOnlyCommands() {
        var contributions = McpToolContributions.load(getClass().getClassLoader());
        var indexed = contributions.worldGroups().stream().flatMap(List::stream).toList();
        assertTrue(indexed.containsAll(List.of(ConsoleCommandMcpController.class, ConsoleMessageMcpController.class)));

        var registry = ConsoleMcpWiring.worldRegistry(stub, getClass().getClassLoader());
        assertNotNull(registry.find("run_command"));
        var dispatcher = new McpToolDispatcher(registry, null);
        var snapshot = dispatcher.snapshot();
        var rpc = new McpController(new McpDebug("fixture", System::nanoTime), dispatcher);
        var listed = rpc.receive(null, """
                {"jsonrpc":"2.0","id":1,"method":"tools/list"}
                """).body().getAsJsonObject("result").getAsJsonArray("tools");
        assertEquals(4, listed.size());
        assertEquals(contributions.catalogOnly().catalog(), listed);
        assertEquals(List.of(snapshot.getTools().get("run_command")), commandsOnly(snapshot).getTools());
        assertEquals(4, new ToolSelection(snapshot, tool -> true).getTools().size());
        for (String name : List.of("run_command", "log_message", "warn_message", "error_message")) {
            var wire = listed.asList().stream().map(row -> row.getAsJsonObject())
                    .filter(row -> name.equals(row.get("name").getAsString())).findFirst().orElseThrow();
            boolean command = name.equals("run_command");
            var tool = snapshot.getTools().get(name);
            assertEquals(command ? Group.CHAT : Group.ACTION, tool.getContributionGroup());
            assertEquals(ToolGuard.NONE, registry.find(name).meta().guard());
            assertEquals(ToolThread.TICK, registry.find(name).meta().thread());
            assertFalse(wire.has("_meta"));
            assertEquals(tool.getDescription(), wire.get("description").getAsString());
            assertEquals(ModJson.toTree(tool.getInputSchema()), wire.get("inputSchema"));
        }
    }

    @Test
    public void authorizedCommandsPreserveInputAndReceiptsAndNeverReachBroadcastTools() {
        var registry = ConsoleMcpWiring.worldRegistry(stub, getClass().getClassLoader());
        try (var dispatcher = new McpToolDispatcher(registry, session)) {
            for (String name : List.of("log_message", "warn_message", "error_message",
                    "log_mesage", "warn_mesage", "error_mesage")) {
                assertNotNull(registry.resolveMcpCall(name));
                assertThrows(McpException.class, () -> dispatcher.callModel(commandsOnly(dispatcher.snapshot()),
                        name, Map.of("param", Map.of("message", "hidden"))));
            }
            assertTrue(commands.isEmpty());
            String multiline = "list\ntime query daytime";
            assertCommandReceipt(dispatcher, "run_command", multiline);
            assertCommandReceipt(dispatcher, "run_commnad", "list");
            assertEquals(List.of(multiline, "list"), commands);
        }
    }

    @Test
    public void bothPathsCorrectOnlyTheCommandEnvelopeAndUniqueTypos() {
        var registry = ConsoleMcpWiring.worldRegistry(stub, getClass().getClassLoader());
        try (var dispatcher = new McpToolDispatcher(registry, session)) {
            var snapshot = dispatcher.snapshot();
            String raw = "  list\ntime query daytime  ";
            var flat = Map.of("command", raw);
            var typo = Map.of("param", Map.of("commnad", raw));
            var stringified = Map.of("param", ModJson.stringify(flat));
            for (var args : List.of(flat, typo, stringified)) {
                assertFalse(dispatcher.callModel(commandsOnly(snapshot), "run_commnad", args)
                        .result().has("isError"));
                assertFalse(external(dispatcher, "RUN-COMMAND", args).has("isError"));
            }
            assertEquals(List.of(raw, raw, raw, raw, raw, raw), commands);
        }
    }

    @Test
    public void duplicateKeysAreRejectedBeforeBindingEvenInsideEncodedContainers() {
        var registry = ConsoleMcpWiring.worldRegistry(stub, getClass().getClassLoader());
        try (var dispatcher = new McpToolDispatcher(registry, session)) {
            var rpc = new McpController(new McpDebug("fixture", System::nanoTime), dispatcher);
            var reply = rpc.receive(null, """
                    {"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"run_command",
                    "arguments":{"param":{"command":"one","command":"two"}}}}
                    """);
            assertEquals(-32600, reply.body().getAsJsonObject("error").get("code").getAsInt());
            var duplicate = Map.of("param", "{\"command\":\"one\",\"command\":\"two\"}");
            assertTrue(dispatcher.callModel(commandsOnly(dispatcher.snapshot()), "run_command", duplicate)
                    .result().get("isError").getAsBoolean());
            assertTrue(external(dispatcher, "run_command", duplicate).get("isError").getAsBoolean());
            assertTrue(commands.isEmpty());

            String text = "  say \"quoted\" \\ ,} ,] ```json\n{}\n```  ";
            String param = "{\"command\":" + ModJson.stringify(text) + ",}";
            var encoded = Map.of("param", ModJson.stringify(param));
            assertFalse(dispatcher.callModel(commandsOnly(dispatcher.snapshot()), "run_command", encoded)
                    .result().has("isError"));
            assertFalse(external(dispatcher, "run_command", Map.of("param", "```json\n" + param + "\n```"))
                    .has("isError"));
            assertEquals(List.of(text, text), commands);
        }
    }

    @Test
    public void fragmentsAndUnrelatedOrConflictingInputsCannotRunCommands() {
        var registry = ConsoleMcpWiring.worldRegistry(stub, getClass().getClassLoader());
        try (var dispatcher = new McpToolDispatcher(registry, session)) {
            var snapshot = dispatcher.snapshot();
            var valid = Map.of("param", Map.of("command", "list"));
            for (String name : List.of("r", "run", "command", "other_run_command", "run_command_extra")) {
                assertThrows(McpException.class, () -> dispatcher.callModel(commandsOnly(snapshot), name, valid));
                assertTrue(external(dispatcher, name, valid).get("isError").getAsBoolean());
            }
            for (var args : List.<Map<String, ?>>of(Map.of(), Map.of("param", Map.of("message", "list")),
                    Map.of("message", "list"), Map.of("param", Map.of("command", 1)),
                    Map.of("param", Map.of("command", "list"), "command", "other"),
                    Map.of("param", Map.of("command", "list", "commnad", "other")),
                    Map.of("param", Map.of("command", "list", "message", "other")))) {
                assertTrue(dispatcher.callModel(commandsOnly(snapshot), "run_command", args)
                        .result().get("isError").getAsBoolean());
                assertTrue(external(dispatcher, "run_command", args).get("isError").getAsBoolean());
            }
            assertTrue(commands.isEmpty());
        }
    }

    private static JsonObject external(McpToolDispatcher dispatcher, String name, Map<?, ?> arguments) {
        var rpc = new McpController(new McpDebug("fixture", System::nanoTime), dispatcher);
        String request = ModJson.stringify(Map.of("jsonrpc", "2.0", "method", "tools/call", "id", 7,
                "params", Map.of("name", name, "arguments", arguments)));
        return rpc.receive(null, request).body().getAsJsonObject("result");
    }

    private static final class QueryMcpController {
        @McpTool(description = "Lookup")
        void lookup(String key) { throw new AssertionError("Invalid arguments must not reach lookup"); }
    }

    @Test
    public void argumentsCannotSwitchALookupIntoAnAuthorizedCommand() throws IOException {
        var root = temporary.newFolder("query").toPath();
        var index = root.resolve(ToolContributionIndex.RESOURCE);
        Files.createDirectories(index.getParent());
        Files.writeString(index, "SENSE 10 " + QueryMcpController.class.getName() + "\n");
        try (var loader = new URLClassLoader(new URL[]{root.toUri().toURL()}, getClass().getClassLoader())) {
            var registry = McpToolContributions.load(loader).worldRegistry(
                    type -> type == QueryMcpController.class
                            ? new QueryMcpController() : ConsoleMcpWiring.resolveTool(type, stub),
                    (entry, args) -> entry.invoke(args, ModJson.toMap(args)),
                    type -> ConsoleMcpWiring.resolveService(type, stub));
            try (var dispatcher = new McpToolDispatcher(registry, session)) {
                var snapshot = dispatcher.snapshot();
                var authorized = new ToolSelection(snapshot, tool ->
                        tool.getCapability() == ToolCapability.COMMAND || tool.getName().equals("lookup"));
                assertTrue(authorized.getTools().contains(snapshot.getTools().get("lookup")));
                assertTrue(authorized.getTools().contains(snapshot.getTools().get("run_command")));
                var rejected = dispatcher.callModel(authorized, "lookup",
                        Map.of("param", Map.of("message", "hidden")));
                assertTrue(rejected.result().get("isError").getAsBoolean());
                var args = Map.of("param", Map.of("command", "time query daytime"));
                for (String name : List.of("lookup", "lookpu")) {
                    assertTrue(dispatcher.callModel(authorized, name, args)
                            .result().get("isError").getAsBoolean());
                    assertTrue(external(dispatcher, name, args).get("isError").getAsBoolean());
                }
                assertTrue(commands.isEmpty());
            }
        }
    }

    private static void assertCommandReceipt(McpToolDispatcher dispatcher, String name, String command) {
        JsonObject result = dispatcher.callModel(commandsOnly(dispatcher.snapshot()), name,
                Map.of("param", Map.of("command", command))).result();
        assertFalse(result.has("isError"));
        String text = result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
        var receipt = ModJson.parseObject(text);
        assertTrue(receipt.get("success").getAsBoolean());
        assertEquals("stub", receipt.get("output").getAsString());
    }
}
