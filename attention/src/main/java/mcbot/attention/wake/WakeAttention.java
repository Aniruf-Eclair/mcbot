package mcbot.attention.wake;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mcbot.attention.exception.AttentionException;
import mcbot.attention.wake.constant.WakeLimits;
import mcbot.attention.wake.domain.WakeProposal;
import mcbot.attention.wake.domain.WakeSignal;
import mcbot.attention.wake.domain.WakeSourceMetadata;
import mcbot.attention.wake.enums.WakeDecision;
import mcbot.attention.wake.enums.WakePriority;

/**
 * Pure server-tick state machine for wake proposals: source validation, scope checks, event merge, per-source
 * cooldown, priority/deadline ordering, expiry pruning, revoke, reset, and bounded active candidates.
 * It never reads world state, never spawns threads, and advances only through explicit tick values.
 */
public final class WakeAttention {
    private static final Comparator<WakeProposal> READY_ORDER = Comparator
            .comparingInt((WakeProposal proposal) -> priorityRank(proposal.getPriority()))
            .thenComparingLong(WakeProposal::getExpiresTick)
            .thenComparingLong(WakeProposal::getCreatedAtTick)
            .thenComparingLong(WakeProposal::getProposalId);

    private final WakeSourceRegistry registry;
    private final int maxActiveProposals;
    private final int defaultTtlTicks;
    private final Map<String, WakeProposal> active = new LinkedHashMap<>();
    private final Map<String, Long> lastAcceptedTicks = new HashMap<>();
    private final int[] decisionCounts = new int[WakeDecision.values().length];

    private long nextProposalId = 1;
    private long lastTick = -1;
    private int expiredCount;
    private int revokedCount;
    private String dimensionKey;
    private long bindingGeneration;

    public WakeAttention(WakeSourceRegistry registry) {
        this(registry, WakeLimits.MAX_ACTIVE_PROPOSALS, WakeLimits.DEFAULT_TTL_TICKS);
    }

    public WakeAttention(WakeSourceRegistry registry, int maxActiveProposals, int defaultTtlTicks) {
        if (registry == null) {
            throw new AttentionException("wake.invalid_registry", "Wake source registry is null");
        }
        if (maxActiveProposals <= 0) {
            throw new AttentionException("wake.invalid_limits", "maxActiveProposals must be positive");
        }
        if (defaultTtlTicks <= 0) {
            throw new AttentionException("wake.invalid_limits", "defaultTtlTicks must be positive");
        }
        this.registry = registry;
        this.maxActiveProposals = maxActiveProposals;
        this.defaultTtlTicks = defaultTtlTicks;
    }

    /**
     * Binds the current dimension and binding generation. An unbound/blank dimension or non-positive generation
     * leaves the state machine unbound so every signal is rejected with {@code REJECTED_SCOPE}.
     * Clears active candidates and source cooldowns; keeps decision counters and the tick clock.
     */
    public void setScope(String dimensionKey, long bindingGeneration) {
        boolean valid = dimensionKey != null && !dimensionKey.isBlank() && bindingGeneration > 0;
        this.dimensionKey = valid ? dimensionKey : null;
        this.bindingGeneration = valid ? bindingGeneration : 0;
        active.clear();
        lastAcceptedTicks.clear();
    }

    /**
     * Validates and applies one detached signal at the given server tick.
     * Expired active candidates are pruned before matching, so an expired proposal never absorbs a new signal.
     */
    public WakeDecision intake(WakeSignal signal, long nowTick) {
        if (nowTick < 0) return record(WakeDecision.REJECTED_INVALID);
        if (lastTick >= 0 && nowTick < lastTick) return record(WakeDecision.REJECTED_STALE);
        long previousTick = lastTick;
        lastTick = nowTick;

        if (signal == null) return record(WakeDecision.REJECTED_INVALID);
        String sourceId = signal.getSourceId();
        if (sourceId == null || sourceId.isBlank()) return record(WakeDecision.REJECTED_INVALID);
        WakeSourceMetadata source = registry.metadata(sourceId).orElse(null);
        if (source == null) return record(WakeDecision.REJECTED_UNKNOWN_SOURCE);

        long serverTick = signal.getServerTick();
        if (serverTick < 0 || serverTick > nowTick || signal.getExpiresTick() < 0) {
            return record(WakeDecision.REJECTED_INVALID);
        }
        if (!isBound()) return record(WakeDecision.REJECTED_SCOPE);
        String signalDimension = signal.getDimensionKey();
        if (signalDimension != null && !signalDimension.isBlank() && !signalDimension.equals(dimensionKey)) {
            return record(WakeDecision.REJECTED_SCOPE);
        }
        long signalGeneration = signal.getBindingGeneration();
        if (signalGeneration != 0 && signalGeneration != bindingGeneration) {
            return record(WakeDecision.REJECTED_SCOPE);
        }
        if (previousTick >= 0 && serverTick < previousTick) return record(WakeDecision.REJECTED_STALE);

        WakePriority priority = signal.getPriority() != null ? signal.getPriority() : source.getPriority();
        if (priority == null) priority = WakePriority.NORMAL;
        int ttlTicks = source.getTtlTicks() > 0 ? source.getTtlTicks() : defaultTtlTicks;
        long expiresTick = signal.getExpiresTick() > 0 ? signal.getExpiresTick() : safeAdd(nowTick, ttlTicks);
        if (expiresTick <= nowTick) return record(WakeDecision.REJECTED_STALE);

        pruneExpired(nowTick);

        String eventId = normalize(signal.getEventId());
        String dedupeKey = dedupeKey(sourceId, eventId, signal.getSubject(), signal.getTaskId());
        WakeProposal existing = active.get(dedupeKey);
        if (existing != null) {
            merge(existing, signal, priority, expiresTick, nowTick);
            return record(WakeDecision.MERGED);
        }

        int cooldownTicks = source.getCooldownTicks() > 0
                ? source.getCooldownTicks() : WakeLimits.DEFAULT_COOLDOWN_TICKS;
        Long lastAccepted = lastAcceptedTicks.get(sourceId);
        if (cooldownTicks > 0 && lastAccepted != null && nowTick - lastAccepted < cooldownTicks) {
            return record(WakeDecision.SUPPRESSED_COOLDOWN);
        }
        if (active.size() >= maxActiveProposals) {
            return record(WakeDecision.DROPPED_PROPOSAL_LIMIT);
        }

        WakeProposal proposal = new WakeProposal();
        proposal.setProposalId(nextProposalId++);
        proposal.setSourceId(sourceId);
        proposal.setSubject(signal.getSubject());
        proposal.setTaskId(signal.getTaskId());
        proposal.setReason(signal.getReason());
        proposal.setEventId(eventId);
        proposal.setEvidence(truncateEvidence(signal.getEvidence()));
        proposal.setDimensionKey(signalDimension != null && !signalDimension.isBlank()
                ? signalDimension : dimensionKey);
        proposal.setPriority(priority);
        proposal.setCreatedAtTick(nowTick);
        proposal.setUpdatedAtTick(nowTick);
        proposal.setExpiresTick(expiresTick);
        proposal.setMergedCount(0);
        proposal.setBindingGeneration(signalGeneration != 0 ? signalGeneration : bindingGeneration);
        active.put(dedupeKey, proposal);
        lastAcceptedTicks.put(sourceId, nowTick);
        return record(WakeDecision.ACCEPTED);
    }

    /**
     * Prunes expired candidates at {@code nowTick}, then removes and returns all remaining active proposals in
     * wake order: URGENT &gt; HIGH &gt; NORMAL &gt; LOW, earlier expiresTick, earlier createdAtTick, lower proposalId.
     * Returned proposals are never returned again.
     */
    public List<WakeProposal> drainReady(long nowTick) {
        if (nowTick < 0) return List.of();
        if (lastTick >= 0 && nowTick < lastTick) return List.of();
        lastTick = nowTick;
        pruneExpired(nowTick);
        if (active.isEmpty()) return List.of();
        var ready = new ArrayList<>(active.values());
        active.clear();
        ready.sort(READY_ORDER);
        return List.copyOf(ready);
    }

    /**
     * Revokes active proposals matching every specified criterion; null criteria are wildcards. Calling with no
     * criteria revokes nothing. An eventId criterion is ignored when blank.
     */
    public int revoke(String sourceId, String subject, String taskId, String eventId) {
        boolean hasSource = sourceId != null;
        boolean hasSubject = subject != null;
        boolean hasTask = taskId != null;
        boolean hasEvent = eventId != null && !eventId.isBlank();
        if (!hasSource && !hasSubject && !hasTask && !hasEvent) return 0;
        int before = active.size();
        active.values().removeIf(proposal -> (!hasSource || sourceId.equals(proposal.getSourceId()))
                && (!hasSubject || subject.equals(proposal.getSubject()))
                && (!hasTask || taskId.equals(proposal.getTaskId()))
                && (!hasEvent || eventId.equals(proposal.getEventId())));
        int removed = before - active.size();
        revokedCount += removed;
        return removed;
    }

    /** Revokes by source+subject+taskId criteria (null components are wildcards, eventId is not constrained). */
    public int revoke(String sourceId, String subject, String taskId) {
        return revoke(sourceId, subject, taskId, null);
    }

    /** Revokes matching active proposals with the given eventId across all sources. */
    public int revokeEvent(String eventId) {
        return revoke(null, null, null, eventId);
    }

    /** Revokes matching active proposals for the given source with the given eventId. */
    public int revokeEvent(String sourceId, String eventId) {
        return revoke(sourceId, null, null, eventId);
    }

    /** Clears candidates, cooldowns, scope, clock, and counters. Proposal ids stay monotonic per instance. */
    public void reset() {
        active.clear();
        lastAcceptedTicks.clear();
        dimensionKey = null;
        bindingGeneration = 0;
        lastTick = -1;
        expiredCount = 0;
        revokedCount = 0;
        Arrays.fill(decisionCounts, 0);
    }

    private void merge(WakeProposal proposal, WakeSignal signal, WakePriority priority, long expiresTick,
            long nowTick) {
        proposal.setUpdatedAtTick(nowTick);
        proposal.setExpiresTick(Math.max(proposal.getExpiresTick(), expiresTick));
        proposal.setMergedCount(proposal.getMergedCount() + 1);
        if (priority.ordinal() < priorityRank(proposal.getPriority())) proposal.setPriority(priority);
        if (signal.getReason() != null && !signal.getReason().isBlank()) proposal.setReason(signal.getReason());
        if (signal.getEvidence() != null && !signal.getEvidence().isBlank()) {
            proposal.setEvidence(truncateEvidence(signal.getEvidence()));
        }
        if (proposal.getSubject() == null && signal.getSubject() != null) proposal.setSubject(signal.getSubject());
        if (proposal.getTaskId() == null && signal.getTaskId() != null) proposal.setTaskId(signal.getTaskId());
    }

    private void pruneExpired(long nowTick) {
        if (active.isEmpty()) return;
        var iterator = active.values().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getExpiresTick() <= nowTick) {
                iterator.remove();
                expiredCount++;
            }
        }
    }

    private static String dedupeKey(String sourceId, String eventId, String subject, String taskId) {
        if (eventId != null) return sourceId + "\u0000e\u0000" + eventId;
        return sourceId + "\u0000d\u0000" + nullToEmpty(subject) + "\u0000" + nullToEmpty(taskId);
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String truncateEvidence(String evidence) {
        if (evidence == null || evidence.length() <= WakeLimits.MAX_EVIDENCE_LENGTH) return evidence;
        return evidence.substring(0, WakeLimits.MAX_EVIDENCE_LENGTH);
    }

    private static long safeAdd(long tick, int delta) {
        return tick > Long.MAX_VALUE - delta ? Long.MAX_VALUE : tick + delta;
    }

    private static int priorityRank(WakePriority priority) {
        return priority == null ? WakePriority.NORMAL.ordinal() : priority.ordinal();
    }

    private WakeDecision record(WakeDecision decision) {
        decisionCounts[decision.ordinal()]++;
        return decision;
    }

    public int activeCount() {
        return active.size();
    }

    public int count(WakeDecision decision) {
        return decision == null ? 0 : decisionCounts[decision.ordinal()];
    }

    public Map<WakeDecision, Integer> decisionCounts() {
        var copy = new EnumMap<WakeDecision, Integer>(WakeDecision.class);
        for (WakeDecision decision : WakeDecision.values()) {
            copy.put(decision, decisionCounts[decision.ordinal()]);
        }
        return Collections.unmodifiableMap(copy);
    }

    public int expiredCount() {
        return expiredCount;
    }

    public int revokedCount() {
        return revokedCount;
    }

    public WakeSourceRegistry registry() {
        return registry;
    }

    public int maxActiveProposals() {
        return maxActiveProposals;
    }

    public int defaultTtlTicks() {
        return defaultTtlTicks;
    }

    public String scopeDimension() {
        return dimensionKey;
    }

    public long scopeBindingGeneration() {
        return bindingGeneration;
    }

    public boolean isBound() {
        return dimensionKey != null && bindingGeneration > 0;
    }

    public long lastTick() {
        return lastTick;
    }
}
