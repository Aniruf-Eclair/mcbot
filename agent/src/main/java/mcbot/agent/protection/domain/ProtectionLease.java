package mcbot.agent.protection.domain;

import java.util.List;
import java.util.Set;
import lombok.Builder;
import lombok.Data;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import mcbot.common.basic.BasicResult;

@Data
@Builder
public final class ProtectionLease implements BasicResult {
    private final String leaseId;
    private final ProtectionSubset subset;
    private final String owner;
    private final ProtectionReason reason;
    private final Set<String> eventIds;
    private final List<ToolRuntimeRef> toolRuntimeRefs;
    private final long sessionGeneration;
}