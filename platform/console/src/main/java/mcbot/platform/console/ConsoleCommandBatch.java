package mcbot.platform.console;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;

/** Splits multiline command strings and aggregates per-line results. */
public final class ConsoleCommandBatch {
    private ConsoleCommandBatch() {}

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public static ConsoleCommandResult run(
            @InfoParam(ParamTag.GOAL) ConsoleCommandParam param, Function<String, ConsoleCommandResult> execute) {
        String raw = param.getCommand();
        if (raw == null || raw.isBlank()) return ConsoleCommandResult.fail("Command must not be empty");
        var lines = parseNonBlankLines(raw);
        if (lines.size() == 1) return execute.apply(lines.get(0));
        var results = new ArrayList<ConsoleCommandResult>(lines.size());
        for (String line : lines) results.add(execute.apply(line));
        return aggregate(results);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public static List<String> parseNonBlankLines(String raw) {
        String[] split = raw.split("\\R");
        List<String> lines = new ArrayList<>();
        for (String segment : split) {
            String stripped = segment.strip();
            if (!stripped.isEmpty()) {
                lines.add(stripped);
            }
        }
        return List.copyOf(lines);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public static ConsoleCommandResult aggregate(@InfoParam(ParamTag.RESULT) List<ConsoleCommandResult> parts) {
        if (parts.isEmpty()) {
            return ConsoleCommandResult.fail("Command must not be empty");
        }
        boolean success = true;
        List<String> combined = new ArrayList<>();
        for (ConsoleCommandResult part : parts) {
            if (!part.isSuccess()) {
                success = false;
            }
            if (part.getLines() != null) {
                combined.addAll(part.getLines());
            }
        }
        return ConsoleCommandResult.ok(combined, success);
    }
}
