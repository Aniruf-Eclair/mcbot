package mcbot.mcp.task;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import mcbot.mcp.task.domain.TaskQueueListResult;
import mcbot.mcp.task.domain.TaskQueueListRow;
import mcbot.task.scheduler.TaskOrigin;
import mcbot.task.scheduler.TaskQueue;
import mcbot.task.spec.TaskSnapshot;

/** Copies scheduler views into the MCP result. Does not schedule or edit tasks. */
final class TaskQueueListRows {
    private TaskQueueListRows() {}

    static TaskQueueListResult from(Map<TaskOrigin, TaskQueue.View> queues) {
        var rows = new ArrayList<TaskQueueListRow>();
        if (queues != null) {
            for (var origin : TaskOrigin.values()) append(rows, origin, queues.get(origin));
        }
        var result = new TaskQueueListResult();
        result.setTasks(List.copyOf(rows));
        return result;
    }

    private static void append(List<TaskQueueListRow> rows, TaskOrigin origin, TaskQueue.View view) {
        if (view == null) return;
        append(rows, origin, view.running());
        append(rows, origin, view.queued());
        append(rows, origin, view.inactive());
    }

    private static void append(List<TaskQueueListRow> rows, TaskOrigin origin, List<TaskSnapshot> snapshots) {
        if (snapshots == null) return;
        for (var snapshot : snapshots) rows.add(row(origin, snapshot));
    }

    private static TaskQueueListRow row(TaskOrigin origin, TaskSnapshot snapshot) {
        var row = new TaskQueueListRow();
        row.setOrigin(origin);
        row.setId(snapshot.id());
        row.setRun(snapshot.run());
        row.setStatus(snapshot.status());
        row.setCompleted(snapshot.completed());
        row.setRemaining(snapshot.remaining());
        row.setResources(List.copyOf(snapshot.spec().resources()));
        return row;
    }
}
