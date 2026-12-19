package mcbot.agent.protection.domain;

import java.util.List;
import java.util.Set;
import lombok.Data;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import mcbot.common.basic.BasicResult;

/** Checkpoint-serializable lease snapshot. */
@Data
public final class ProtectionLeaseRecord implements BasicResult {
    private final String leaseId;
    private final ProtectionSubset subset;
    private final String owner;
    private final ProtectionReason reason;
    private final Set<String> eventIds;
    private final List<ToolRuntimeRef> toolRuntimeRefs;
    private final long sessionGeneration;

    public ProtectionLease toLease() {
        return ProtectionLease.builder()
                .leaseId(leaseId)
                .subset(subset)
                .owner(owner)
                .reason(reason)
                .eventIds(eventIds)
                .toolRuntimeRefs(toolRuntimeRefs)
                .sessionGeneration(sessionGeneration)
                .build();
    }

    public static ProtectionLeaseRecord from(ProtectionLease lease) {
        return new ProtectionLeaseRecord(lease.getLeaseId(), lease.getSubset(), lease.getOwner(), lease.getReason(),
                lease.getEventIds(), lease.getToolRuntimeRefs(), lease.getSessionGeneration());
    }
}