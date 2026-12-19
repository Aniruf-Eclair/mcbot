package mcbot.agent.protection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import mcbot.agent.context.ProtectedEvents;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.domain.ProtectionLeaseRecord;
import mcbot.agent.context.domain.QueryWindowProtection;
import mcbot.agent.protection.domain.ToolRuntimeRef;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Lease table and P aggregation for one agent host. */
public final class ContextProtection {
    private static final Logger LOG = LoggerFactory.getLogger(ContextProtection.class);
    public static final String OWNER_SESSION = "agent:session";
    public static final String LEASE_RECENT = "agent:session:recent";
    private final ConcurrentHashMap<String, ProtectionLease> leases = new ConcurrentHashMap<>();
    private volatile long sessionGeneration;

    public long sessionGeneration() {
        return sessionGeneration;
    }

    public synchronized void bumpSessionGeneration() {
        sessionGeneration++;
        leases.entrySet().removeIf(entry -> entry.getValue().getSessionGeneration() != sessionGeneration);
        LOG.info("Agent context protection session_generation={} active_leases={}", sessionGeneration, leases.size());
    }

  public String register(ProtectionLease lease) {
        if (lease.getSessionGeneration() != sessionGeneration) {
            lease = ProtectionLease.builder()
                    .leaseId(lease.getLeaseId())
                    .subset(lease.getSubset())
                    .owner(lease.getOwner())
                    .reason(lease.getReason())
                    .eventIds(lease.getEventIds())
                    .toolRuntimeRefs(lease.getToolRuntimeRefs())
                    .sessionGeneration(sessionGeneration)
                    .build();
        }
        leases.put(lease.getLeaseId(), lease);
        return lease.getLeaseId();
    }

    public void release(String leaseId) {
        leases.remove(leaseId);
    }

  public Set<String> aggregateEventIds() {
        var ids = new HashSet<String>();
        for (var lease : leases.values()) {
            if (lease.getSessionGeneration() != sessionGeneration) continue;
            if (lease.getEventIds() != null) ids.addAll(lease.getEventIds());
        }
        return ids;
    }

    /** WORK/TOOL/CONSTRAINT only — RECENT is already enforced via configured protected turns. */
    public Set<String> aggregateCompactionEventIds() {
        var ids = new HashSet<String>();
        for (var lease : leases.values()) {
            if (lease.getSessionGeneration() != sessionGeneration) continue;
            if (lease.getSubset() == ProtectionSubset.RECENT) continue;
            if (lease.getEventIds() != null) ids.addAll(lease.getEventIds());
        }
        return ids;
    }

  public int releaseIf(Predicate<ProtectionLease> releasable) {
        int released = 0;
        for (var entry : leases.entrySet()) {
            if (entry.getValue().getSessionGeneration() != sessionGeneration) continue;
            if (releasable.test(entry.getValue())) {
                if (leases.remove(entry.getKey(), entry.getValue())) released++;
            }
        }
        return released;
    }

    public int releaseEndedWork(Predicate<ProtectionLease> ended) {
        if (ended == null) return 0;
        return releaseIf(lease -> lease.getSubset() == ProtectionSubset.WORK && ended.test(lease));
    }

    public List<ToolRuntimeRef> aggregateToolRuntimeRefs() {
        var refs = new ArrayList<ToolRuntimeRef>();
        for (var lease : leases.values()) {
            if (lease.getSessionGeneration() != sessionGeneration) continue;
            if (lease.getSubset() != ProtectionSubset.TOOL) continue;
            if (lease.getToolRuntimeRefs() != null) refs.addAll(lease.getToolRuntimeRefs());
        }
        return List.copyOf(refs);
    }

    public QueryWindowProtection queryWindowProtection() {
        var invocations = new HashSet<String>();
        for (ToolRuntimeRef ref : aggregateToolRuntimeRefs()) {
            if (ref != null && ref.getInvocationId() != null) invocations.add(ref.getInvocationId());
        }
        var hint = new QueryWindowProtection();
        hint.setEventIds(Set.copyOf(aggregateEventIds()));
        hint.setToolInvocationIds(Set.copyOf(invocations));
        return hint;
    }

    /** WORK / CONSTRAINT eventIds for request verification (RECENT + TOOL enforced via other checks). */
    public Set<String> aggregateMandatoryEventIds() {
        var ids = new HashSet<String>();
        for (var lease : leases.values()) {
            if (lease.getSessionGeneration() != sessionGeneration) continue;
            if (lease.getSubset() != ProtectionSubset.WORK && lease.getSubset() != ProtectionSubset.CONSTRAINT) {
                continue;
            }
            if (lease.getEventIds() != null) ids.addAll(lease.getEventIds());
        }
        return ids;
    }

    public void releaseAllToolLeases() {
        leases.entrySet().removeIf(entry -> entry.getValue().getSessionGeneration() == sessionGeneration
                && entry.getValue().getSubset() == ProtectionSubset.TOOL);
    }

  public void refreshRecentLease(
      List<PublicChatTurn> turns, int protectedTurns) {
        release(LEASE_RECENT);
        var eventIds = ProtectedEvents.recentEventIds(turns, protectedTurns);
        if (eventIds.isEmpty()) return;
        register(ProtectionLease.builder()
                .leaseId(LEASE_RECENT)
                .subset(ProtectionSubset.RECENT)
                .owner(OWNER_SESSION)
                .reason(ProtectionReason.RECENT_TURNS)
                .eventIds(eventIds)
                .sessionGeneration(sessionGeneration)
                .build());
    }

  public void protectOpenToolChain(
      String queryId,
      Set<String> eventIds,
      List<ToolRuntimeRef> runtimeRefs) {
        if (queryId == null || queryId.isBlank()) return;
        String leaseId = "tool:" + queryId;
        var previous = leases.get(leaseId);
        var mergedEvents = new HashSet<String>();
        if (previous != null && previous.getEventIds() != null) mergedEvents.addAll(previous.getEventIds());
        if (eventIds != null) mergedEvents.addAll(eventIds);
        var mergedRefs = new ArrayList<ToolRuntimeRef>();
        if (previous != null && previous.getToolRuntimeRefs() != null) {
            mergedRefs.addAll(previous.getToolRuntimeRefs());
        }
        if (runtimeRefs != null) mergedRefs.addAll(runtimeRefs);
        register(ProtectionLease.builder()
                .leaseId(leaseId)
                .subset(ProtectionSubset.TOOL)
                .owner(OWNER_SESSION)
                .reason(ProtectionReason.OPEN_TOOL_CHAIN)
                .eventIds(Set.copyOf(mergedEvents))
                .toolRuntimeRefs(List.copyOf(mergedRefs))
                .sessionGeneration(sessionGeneration)
                .build());
    }

    public void releaseToolQuery(String queryId) {
        if (queryId == null) return;
        release("tool:" + queryId);
    }

    /** Drop closed invocations from the in-flight lease; merge still applies across open HTTP batches. */
    public void closeToolInvocations(String queryId, Set<String> invocationIds) {
        if (queryId == null || queryId.isBlank() || invocationIds == null || invocationIds.isEmpty()) return;
        String leaseId = "tool:" + queryId;
        var previous = leases.get(leaseId);
        if (previous == null || previous.getToolRuntimeRefs() == null) return;
        var open = new ArrayList<ToolRuntimeRef>();
        for (ToolRuntimeRef ref : previous.getToolRuntimeRefs()) {
            if (ref == null || ref.getInvocationId() == null) continue;
            if (!invocationIds.contains(ref.getInvocationId())) open.add(ref);
        }
        if (open.size() == previous.getToolRuntimeRefs().size()) return;
        register(ProtectionLease.builder()
                .leaseId(leaseId)
                .subset(ProtectionSubset.TOOL)
                .owner(OWNER_SESSION)
                .reason(ProtectionReason.OPEN_TOOL_CHAIN)
                .eventIds(previous.getEventIds())
                .toolRuntimeRefs(List.copyOf(open))
                .sessionGeneration(sessionGeneration)
                .build());
    }

    public List<ProtectionLeaseRecord> exportLeases() {
        var rows = new ArrayList<ProtectionLeaseRecord>();
        for (var lease : leases.values()) {
            if (lease.getSessionGeneration() != sessionGeneration) continue;
            rows.add(ProtectionLeaseRecord.from(lease));
        }
        return rows;
    }

    public synchronized void importLeases(List<ProtectionLeaseRecord> records, long generation) {
        leases.clear();
        sessionGeneration = generation;
        if (records == null) return;
        for (var record : records) {
            if (record == null) continue;
            leases.put(record.getLeaseId(), record.toLease());
        }
    }

    public int leaseCountsBySubset() {
        return leases.size();
    }
}