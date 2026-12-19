package mcbot.agent.protection;

import java.util.Set;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import mcbot.agent.protection.port.WorkDependencyRegister;

public final class ContextWorkDependencies implements WorkDependencyRegister {
    private final ContextProtection protection;
    private final long generation;

    public ContextWorkDependencies(ContextProtection protection) {
        this.protection = protection;
        generation = protection.sessionGeneration();
    }

    @Override
    public void registerWork(String leaseId, String owner, Set<String> eventIds, String taskId) {
        String resolvedOwner = owner == null || owner.isBlank()
                ? (taskId == null ? "capability:unknown" : "task:" + taskId) : owner;
        var lease = ProtectionLease.builder()
                .leaseId(leaseId)
                .subset(ProtectionSubset.WORK)
                .owner(resolvedOwner)
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(eventIds == null ? Set.of() : Set.copyOf(eventIds))
                .sessionGeneration(generation)
                .build();
        synchronized (protection) {
            if (generation == protection.sessionGeneration()) protection.register(lease);
        }
    }

    @Override
    public void releaseWork(String leaseId) {
        synchronized (protection) {
            if (generation == protection.sessionGeneration()) protection.release(leaseId);
        }
    }
}