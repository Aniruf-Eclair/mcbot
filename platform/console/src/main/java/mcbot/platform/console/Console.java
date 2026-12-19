package mcbot.platform.console;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.domain.ConsoleMessageParam;

/** Static facade for the console product after loader install. */
public final class Console {
    private static volatile ConsoleCommands commands;

    private Console() {}

    public static void install(ConsoleCommands consoleCommands) {
        commands = consoleCommands;
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public static void clear() {
        commands = null;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    public static ConsoleCommandResult run(@InfoParam(ParamTag.GOAL) ConsoleCommandParam param) {
        return requireCommands().run(param);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public static ConsoleCommandResult log(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        return requireCommands().log(param);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public static ConsoleCommandResult warn(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        return requireCommands().warn(param);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public static ConsoleCommandResult error(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        return requireCommands().error(param);
    }

    /** Used by forge MCP wiring after {@link #install}. */
    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public static ConsoleCommands commands() {
        return requireCommands();
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    private static ConsoleCommands requireCommands() {
        ConsoleCommands active = commands;
        if (active == null) {
            throw new IllegalStateException("Console is not installed");
        }
        return active;
    }
}