package mcbot.log.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import mcbot.log.broadcast.PublicLogPorts;
import mcbot.log.broadcast.PublicLogSettings;
import mcbot.mcp.rpc.McpController;
import mcbot.mcp.rpc.McpRpcHandler.ToolReply;
import mcbot.platform.console.Console;
import mcbot.platform.console.ConsoleCommands;
import mcbot.platform.console.ConsoleHost;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.domain.ConsoleMessageParam;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class PublicLogMcpToolsTest {
    private final List<String> logs = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();

    @Before
    public void setUp() {
        logs.clear();
        errors.clear();
        Console.install(new RecordingConsole());
        PublicLogPorts.install(immediateHost());
    }

    @After
    public void tearDown() {
        PublicLogPorts.clear();
        Console.clear();
        PublicLogSettings.reset();
    }

    @Test
    public void success_emitsLogLine() {
        PublicLogSettings.update(true, true, false);
        McpController.Tools tools =
                PublicLogMcpTools.wrap(delegate((params, name, id) -> successReply("ok")));
        tools.call(new JsonObject(), "move", null);
        assertEquals(List.of("› move"), logs);
        assertTrue(errors.isEmpty());
    }

    @Test
    public void failure_emitsErrorLineWithReason() {
        PublicLogSettings.update(true, true, false);
        McpController.Tools tools =
                PublicLogMcpTools.wrap(delegate((params, name, id) -> errorReply("blocked")));
        tools.call(new JsonObject(), "attack", null);
        assertEquals(List.of("› attack: blocked"), errors);
        assertTrue(logs.isEmpty());
    }

    @Test
    public void skipsChangesTool() {
        PublicLogSettings.update(true, true, false);
        McpController.Tools tools =
                PublicLogMcpTools.wrap(delegate((params, name, id) -> successReply("x")));
        tools.call(new JsonObject(), "changes", null);
        assertTrue(logs.isEmpty());
        assertTrue(errors.isEmpty());
    }

    @Test
    public void errorsOnly_skipsSuccessLine() {
        PublicLogSettings.update(true, true, true);
        McpController.Tools tools =
                PublicLogMcpTools.wrap(delegate((params, name, id) -> successReply("ok")));
        tools.call(new JsonObject(), "move", null);
        assertTrue(logs.isEmpty());
    }

    private static ConsoleHost immediateHost() {
        return new ConsoleHost() {
            @Override
            public <T> CompletableFuture<T> submitOnServerThread(Supplier<T> operation) {
                return CompletableFuture.completedFuture(operation.get());
            }

            @Override
            public Executor workers() {
                return Runnable::run;
            }
        };
    }

    private static McpController.Tools delegate(CallFn fn) {
        return new McpController.Tools() {
            @Override
            public JsonArray catalog() {
                return new JsonArray();
            }

            @Override
            public ToolReply call(JsonObject params, String name, JsonElement id) {
                return fn.call(params, name, id);
            }
        };
    }

    private interface CallFn {
        ToolReply call(JsonObject params, String name, JsonElement id);
    }

    private static ToolReply successReply(String text) {
        JsonObject item = new JsonObject();
        item.addProperty("type", "text");
        item.addProperty("text", text);
        JsonArray content = new JsonArray();
        content.add(item);
        JsonObject result = new JsonObject();
        result.add("content", content);
        return new ToolReply(result, null);
    }

    private static ToolReply errorReply(String text) {
        JsonObject result = successReply(text).result();
        result.addProperty("isError", true);
        return new ToolReply(result, null);
    }

    private final class RecordingConsole implements ConsoleCommands {
        @Override
        public ConsoleCommandResult run(ConsoleCommandParam param) {
            return ConsoleCommandResult.ok(List.of(), true);
        }

        @Override
        public ConsoleCommandResult log(ConsoleMessageParam param) {
            logs.add(param.getMessage());
            return ConsoleCommandResult.ok(List.of(param.getMessage()), true);
        }

        @Override
        public ConsoleCommandResult warn(ConsoleMessageParam param) {
            return ConsoleCommandResult.ok(List.of(), true);
        }

        @Override
        public ConsoleCommandResult error(ConsoleMessageParam param) {
            errors.add(param.getMessage());
            return ConsoleCommandResult.ok(List.of(param.getMessage()), true);
        }
    }
}