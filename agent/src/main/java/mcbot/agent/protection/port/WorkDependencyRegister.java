package mcbot.agent.protection.port;

import java.util.Set;

/** Play capabilities declare event-level work dependencies (via agent-integration). */
public interface WorkDependencyRegister {
    void registerWork(String leaseId, String owner, Set<String> eventIds, String taskId);

    void releaseWork(String leaseId);
}