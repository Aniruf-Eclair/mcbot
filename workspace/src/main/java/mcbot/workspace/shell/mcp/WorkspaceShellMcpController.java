package mcbot.workspace.shell.mcp;

import io.swagger.v3.oas.annotations.media.Schema;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.annotation.McpTool;
import mcbot.workspace.enums.WorkspaceDirectory;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.shell.WorkspaceShell;
import mcbot.workspace.shell.constant.ShellLimits;
import mcbot.workspace.shell.domain.ShellParam;
import mcbot.workspace.shell.domain.ShellResult;

@McpTool.Group(thread = ToolThread.WORKER, guard = ToolGuard.NONE, inProcessOnly = true)
public final class WorkspaceShellMcpController {
    private final WorkspaceShell shell;

    public WorkspaceShellMcpController(WorkspaceFiles files) {
        shell = new WorkspaceShell(files, WorkspaceDirectory.SANDBOX.getPath());
    }

    @McpTool(description = "Virtual workspace shell starting in /sandbox. Use pwd, ls, cat, head/tail [-n N], "
            + "find [path] [-name glob], grep [-n] literal, echo, wc [-l|-w|-c] with quotes, |, <, > or >>. "
            + "Run cd, mkdir, touch, cp, mv or rm alone. cd persists. No host programs or parent traversal.")
    public ShellResult workspaceShell(@Schema(description = "One virtual command or pipeline",
            maxLength = ShellLimits.MAX_COMMAND_CHARS) String command) {
        return shell.run(new ShellParam(command));
    }
}
