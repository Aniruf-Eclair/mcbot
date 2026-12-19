package mcbot.platform.console.domain;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Result of {@link mcbot.platform.console.ConsoleCommands}.
 *
 * <p>{@code run}: {@code lines} are raw command feedback (one entry per feedback line); {@code output} is
 * {@code lines} joined with {@code \n}. Multiline command input aggregates per-line results the same way.
 *
 * <p>{@code log} / {@code warn} / {@code error}: a single formatted broadcast line in {@code lines} and
 * {@code output} (plain text, no color codes), matching what players see apart from chat styling. See
 * {@link mcbot.platform.console.constant.ConsoleBroadcastFormat}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConsoleCommandResult implements BasicResult {
    @InfoParam(ParamTag.RESULT)
    boolean success;
    /** Joined {@link #lines}; empty when none. */
    @InfoParam({ParamTag.RESULT, ParamTag.DETAIL})
    String output;
    @InfoParam(ParamTag.COLLECTION)
    List<String> lines;

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public static ConsoleCommandResult ok(@InfoParam(ParamTag.COLLECTION) List<String> lines,
            @InfoParam(ParamTag.RESULT) boolean success) {
        String joined = String.join("\n", lines);
        return new ConsoleCommandResult(success, joined, List.copyOf(lines));
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public static ConsoleCommandResult fail(@InfoParam({ParamTag.RESULT, ParamTag.DETAIL}) String output) {
        return new ConsoleCommandResult(false, output, output.isEmpty() ? List.of() : List.of(output));
    }
}