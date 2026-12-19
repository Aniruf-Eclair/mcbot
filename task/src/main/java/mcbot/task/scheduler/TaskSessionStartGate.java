package mcbot.task.scheduler;

import mcbot.task.spec.TaskSnapshot;

/** Optional cross-queue check before {@link TaskQueue#start(Long)} reserves resources. */
public interface TaskSessionStartGate {

    boolean mayStart(TaskSnapshot candidate);
}