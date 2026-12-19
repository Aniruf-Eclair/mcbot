package mcbot.mcp.task;

import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.task.domain.TaskQueueListResult;
import mcbot.task.scheduler.SessionTaskCoordinator;
import org.springframework.lang.Nullable;

/** Reads one session coordinator. Scheduling stays in {@link SessionTaskCoordinator}. */
@McpTool.Group(thread = ToolThread.WORKER)
@RequiredArgsConstructor
public final class TaskQueueMcpController {
    private final @Nullable SessionTaskCoordinator tasks;

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    @McpTool(agentCapability = ToolCapability.TASK_QUEUE,
            description = "只读列出当前会话任务调度里各来源队列：正在执行、排队与已结束。不提交、不取消、不改变调度。")
    public TaskQueueListResult listTasks() {
        return TaskQueueListRows.from(tasks == null ? null : tasks.list());
    }
}
