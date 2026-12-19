package mcbot.task.scheduler;

import java.util.Collections;
import java.util.Set;

import mcbot.task.spec.TaskResources;
import mcbot.task.spec.TaskSpec;

final class TaskResourceConflicts {
    private TaskResourceConflicts() {}

    static boolean conflicts(TaskSpec left, TaskSpec right) {
        Set<String> a = left.resources();
        Set<String> b = right.resources();
        if (a.contains(TaskResources.EXCLUSIVE) || b.contains(TaskResources.EXCLUSIVE)) return true;
        if (a.isEmpty() || b.isEmpty()) return false;
        return !Collections.disjoint(a, b);
    }
}