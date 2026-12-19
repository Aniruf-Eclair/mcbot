package mcbot.platform.console;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.domain.ConsoleMessageParam;

/**
 * Runs dedicated-server console commands against the live world on the server thread.
 *
 * <p>{@link #run} returns command feedback in {@link ConsoleCommandResult#getLines()}; {@link #log},
 * {@link #warn}, and {@link #error} return one plain-text line per call (same text as the in-game system
 * message, without color codes) via {@link ConsoleCommandResult#getOutput()} /
 * {@link ConsoleCommandResult#getLines()}.
 */
public interface ConsoleCommands {
    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    ConsoleCommandResult run(@InfoParam(ParamTag.GOAL) ConsoleCommandParam param);

    /** Broadcasts {@code {message}} (white, no prefix) to all players; result is the stripped body. */
    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION, MethodTag.OUTCOME})
    ConsoleCommandResult log(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param);

    /** Broadcasts {@code [WARN] {message}}; warning label/body styled in-game, plain {@code [WARN] {message}} in the result. */
    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION, MethodTag.OUTCOME})
    ConsoleCommandResult warn(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param);

    /** Broadcasts {@code [ERROR] {message}}; error label/body styled in-game, plain {@code [ERROR] {message}} in the result. */
    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION, MethodTag.OUTCOME})
    ConsoleCommandResult error(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param);
}