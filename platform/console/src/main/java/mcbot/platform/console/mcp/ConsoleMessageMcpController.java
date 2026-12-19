package mcbot.platform.console.mcp;

import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.tool.ToolGuard;
import mcbot.mcp.annotation.McpTool;
import mcbot.platform.console.ConsoleCommands;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.domain.ConsoleMessageParam;

/** Internal console broadcasts are registered separately from the public chat command. */
@McpTool.Group(guard = ToolGuard.NONE)
@RequiredArgsConstructor
public final class ConsoleMessageMcpController {
    private final ConsoleCommands console;

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    @McpTool(description = "向所有在线玩家广播一条中性系统消息。")
    public ConsoleCommandResult logMessage(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        return console.log(param);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    @McpTool(description = "向所有在线玩家广播一条黄色警告消息。")
    public ConsoleCommandResult warnMessage(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        return console.warn(param);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    @McpTool(description = "向所有在线玩家广播一条红色错误消息。")
    public ConsoleCommandResult errorMessage(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        return console.error(param);
    }
}
