package mcbot.platform.console.mcp;

import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.tool.ToolGuard;
import mcbot.mcp.annotation.McpTool;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;

/** The registry binds the command source. Tool arguments never select it. */
@McpTool.Group(guard = ToolGuard.NONE)
@RequiredArgsConstructor
public final class ConsoleCommandMcpController {
    private final Function<ConsoleCommandParam, ConsoleCommandResult> run;

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    @McpTool(agentCapability = ToolCapability.COMMAND, description = "执行 param.command 中的 Minecraft 命令。游戏内伙伴仅在玩家本轮明确要求执行命令时以自身普通玩家权限使用，不可代替步行或观察。多行按顺序执行，返回合并的执行结果和反馈。")
    public ConsoleCommandResult runCommand(@InfoParam(ParamTag.GOAL) ConsoleCommandParam param) {
        return run.apply(param);
    }
}
