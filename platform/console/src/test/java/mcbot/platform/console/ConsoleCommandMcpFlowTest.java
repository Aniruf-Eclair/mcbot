package mcbot.platform.console;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.domain.ConsoleMessageParam;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** MCP run_command binding and relay through {@link mcbot.platform.console.mcp.ConsoleCommandMcpController}. */
public class ConsoleCommandMcpFlowTest {

    @Test
    public void missingCommandField_rejectedAtBindTime() throws Exception {
        var entry = ConsoleMcpWiring.worldRegistry(recordingConsole(), getClass().getClassLoader())
                .find("run_command");
        JsonObject args = new JsonObject();
        JsonObject param = new JsonObject();
        args.add("param", param);

        try {
            entry.invoke(args, ModJson.toMap(args));
            throw new AssertionError("Expected missing command to fail bind");
        } catch (McpException ex) {
            assertTrue(ex.getMessage().contains("command"));
        }
    }

    @Test
    public void emptyCommandString_reachesConsoleAsBlank() throws Exception {
        RecordingConsole console = recordingConsole();
        var entry = ConsoleMcpWiring.worldRegistry(console, getClass().getClassLoader()).find("run_command");

        JsonObject args = argsWithCommand("   ");
        Object raw = entry.invoke(args, ModJson.toMap(args));

        assertTrue(raw instanceof ConsoleCommandResult);
        assertEquals(false, ((ConsoleCommandResult) raw).isSuccess());
        assertEquals(1, console.params.size());
        assertEquals("   ", console.params.get(0).getCommand());
    }

    @Test
    public void multilineRun_aggregatesPerLineFeedback() throws Exception {
        RecordingConsole console = recordingConsole();
        var entry = ConsoleMcpWiring.worldRegistry(console, getClass().getClassLoader()).find("run_command");

        String multiline = "say a\nsay b";
        Object raw = entry.invoke(argsWithCommand(multiline), ModJson.toMap(argsWithCommand(multiline)));

        assertTrue(raw instanceof ConsoleCommandResult);
        ConsoleCommandResult result = (ConsoleCommandResult) raw;
        assertTrue(result.isSuccess());
        assertEquals("ran:say a\nran:say b", result.getOutput());
        assertEquals(List.of("ran:say a", "ran:say b"), result.getLines());
    }

    @Test
    public void multilineCommand_reachesConsoleAsSingleParam() throws Exception {
        RecordingConsole console = recordingConsole();
        var entry = ConsoleMcpWiring.worldRegistry(console, getClass().getClassLoader()).find("run_command");

        String multiline = "say hi\n\n  time set day\r\n";
        entry.invoke(argsWithCommand(multiline), ModJson.toMap(argsWithCommand(multiline)));

        assertEquals(1, console.params.size());
        assertEquals(multiline, console.params.get(0).getCommand());
    }

    @Test
    public void successPath_mapsDistinctCommands() throws Exception {
        RecordingConsole console = recordingConsole();
        var entry = ConsoleMcpWiring.worldRegistry(console, getClass().getClassLoader()).find("run_command");

        entry.invoke(argsWithCommand("say hi"), ModJson.toMap(argsWithCommand("say hi")));
        entry.invoke(argsWithCommand("/time set day"), ModJson.toMap(argsWithCommand("/time set day")));

        assertEquals(List.of("say hi", "/time set day"), console.commandStrings());
    }

    private static JsonObject argsWithCommand(String command) {
        JsonObject param = new JsonObject();
        param.addProperty("command", command);
        JsonObject args = new JsonObject();
        args.add("param", param);
        return args;
    }

    private static RecordingConsole recordingConsole() {
        return new RecordingConsole();
    }

    private static final class RecordingConsole implements ConsoleCommands {
        final List<ConsoleCommandParam> params = new ArrayList<>();

        @Override
        public ConsoleCommandResult run(ConsoleCommandParam param) {
            params.add(param);
            String command = param.getCommand();
            if (command == null || command.isBlank()) {
                return ConsoleCommandResult.fail("Command must not be empty");
            }
            List<String> lines = ConsoleCommandBatch.parseNonBlankLines(command);
            if (lines.isEmpty()) {
                return ConsoleCommandResult.fail("Command must not be empty");
            }
            if (lines.size() == 1) {
                return ConsoleCommandResult.ok(List.of("ran:" + lines.get(0)), true);
            }
            List<ConsoleCommandResult> parts = new ArrayList<>();
            for (String line : lines) {
                parts.add(ConsoleCommandResult.ok(List.of("ran:" + line), true));
            }
            return ConsoleCommandBatch.aggregate(parts);
        }

        @Override
        public ConsoleCommandResult log(ConsoleMessageParam param) {
            return ConsoleCommandResult.ok(List.of("log:" + param.getMessage()), true);
        }

        @Override
        public ConsoleCommandResult warn(ConsoleMessageParam param) {
            return ConsoleCommandResult.ok(List.of("warn:" + param.getMessage()), true);
        }

        @Override
        public ConsoleCommandResult error(ConsoleMessageParam param) {
            return ConsoleCommandResult.ok(List.of("error:" + param.getMessage()), true);
        }

        List<String> commandStrings() {
            return params.stream().map(ConsoleCommandParam::getCommand).toList();
        }
    }
}