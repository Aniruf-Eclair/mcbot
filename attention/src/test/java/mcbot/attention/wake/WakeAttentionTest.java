package mcbot.attention.wake;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import mcbot.attention.wake.constant.WakeLimits;
import mcbot.attention.wake.domain.WakeProposal;
import mcbot.attention.wake.domain.WakeSignal;
import mcbot.attention.wake.enums.WakeDecision;
import mcbot.attention.wake.enums.WakePriority;
import org.junit.Test;

public class WakeAttentionTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    private final WakeSourceRegistry registry = WakeSourceRegistry.scan(WakeTestSources.AttentionSources.class);

    private WakeAttention bound() {
        WakeAttention attention = new WakeAttention(registry);
        attention.setScope(OVERWORLD, 7);
        return attention;
    }

    @Test
    public void validatesSignalFieldsSourceTickAndScope() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.REJECTED_INVALID, attention.intake(null, 10));
        assertEquals(WakeDecision.REJECTED_INVALID,
                attention.intake(new WakeSignal(" ", 10, 0, null, null, null, "e", "r", 0, null, null), 10));
        assertEquals(WakeDecision.REJECTED_UNKNOWN_SOURCE,
                attention.intake(signal("test.unknown", 10, "e"), 10));
        assertEquals(WakeDecision.REJECTED_INVALID,
                attention.intake(signal("test.plain", 11, "future"), 10));
        assertEquals(WakeDecision.REJECTED_INVALID,
                attention.intake(signal("test.plain", -1, "negative"), 10));
        assertEquals(WakeDecision.REJECTED_INVALID, attention.intake(
                new WakeSignal("test.plain", 10, 0, null, null, null, "neg-expiry", "r", -1, null, null), 10));
        assertEquals(WakeDecision.REJECTED_INVALID, attention.intake(signal("test.plain", 10, "neg-clock"), -1));

        WakeSignal wrongDimension = signal("test.plain", 10, "e1");
        wrongDimension.setDimensionKey(NETHER);
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(wrongDimension, 10));

        WakeSignal wrongGeneration = signal("test.plain", 10, "e2");
        wrongGeneration.setBindingGeneration(8);
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(wrongGeneration, 10));

        WakeSignal expired = signal("test.plain", 10, "e3");
        expired.setExpiresTick(10);
        assertEquals(WakeDecision.REJECTED_STALE, attention.intake(expired, 10));

        WakeSignal valid = signal("test.plain", 10, "e4");
        valid.setDimensionKey(OVERWORLD);
        valid.setBindingGeneration(7);
        assertEquals(WakeDecision.ACCEPTED, attention.intake(valid, 10));

        var proposals = attention.drainReady(10);
        assertEquals(1, proposals.size());
        WakeProposal proposal = proposals.get(0);
        assertEquals("e4", proposal.getEventId());
        assertEquals(OVERWORLD, proposal.getDimensionKey());
        assertEquals(7L, proposal.getBindingGeneration());
        assertEquals(WakePriority.NORMAL, proposal.getPriority());
        assertEquals(50L, proposal.getExpiresTick());
        assertEquals(0, proposal.getMergedCount());
        assertEquals(1, attention.count(WakeDecision.ACCEPTED));
        assertEquals(1, attention.count(WakeDecision.REJECTED_UNKNOWN_SOURCE));
        assertEquals(2, attention.count(WakeDecision.REJECTED_SCOPE));
        assertEquals(1, attention.count(WakeDecision.REJECTED_STALE));
    }

    @Test
    public void unboundScopeRejectsEverySignal() {
        WakeAttention attention = new WakeAttention(registry);
        assertFalse(attention.isBound());
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(signal("test.plain", 10, "e1"), 10));
        attention.setScope("   ", 5);
        assertFalse(attention.isBound());
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(signal("test.plain", 10, "e2"), 10));
        attention.setScope(OVERWORLD, 0);
        assertFalse(attention.isBound());
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(signal("test.plain", 10, "e3"), 10));
        attention.setScope(OVERWORLD, 1);
        assertTrue(attention.isBound());
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 10, "e4"), 10));
    }

    @Test
    public void mergesSameEventIdIntoOneProposal() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                new WakeSignal("test.plain", 10, 0, null, "subject-1", "task-1", "e1", "first", 0, null, "ev1"), 10));

        WakeSignal duplicate = new WakeSignal("test.plain", 12, 0, null, "subject-1", "task-1", "e1",
                "second", 80, WakePriority.URGENT, "ev2");
        assertEquals(WakeDecision.MERGED, attention.intake(duplicate, 12));
        assertEquals(1, attention.activeCount());
        assertEquals(1, attention.count(WakeDecision.ACCEPTED));
        assertEquals(1, attention.count(WakeDecision.MERGED));

        var merged = attention.drainReady(12);
        assertEquals(1, merged.size());
        WakeProposal proposal = merged.get(0);
        assertEquals(1L, proposal.getProposalId());
        assertEquals("e1", proposal.getEventId());
        assertEquals("subject-1", proposal.getSubject());
        assertEquals("task-1", proposal.getTaskId());
        assertEquals("second", proposal.getReason());
        assertEquals("ev2", proposal.getEvidence());
        assertEquals(WakePriority.URGENT, proposal.getPriority());
        assertEquals(10L, proposal.getCreatedAtTick());
        assertEquals(12L, proposal.getUpdatedAtTick());
        assertEquals(80L, proposal.getExpiresTick());
        assertEquals(1, proposal.getMergedCount());
        assertEquals(OVERWORLD, proposal.getDimensionKey());
        assertEquals(7L, proposal.getBindingGeneration());

        assertTrue(attention.drainReady(12).isEmpty());
        assertTrue(attention.drainReady(13).isEmpty());
    }

    @Test
    public void derivedKeyDedupesBlankEventIdBySourceSubjectAndTask() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                new WakeSignal("test.plain", 10, 0, null, "player:1", "task-1", "", "r", 0, null, "ev"), 10));
        assertEquals(WakeDecision.MERGED, attention.intake(
                new WakeSignal("test.plain", 11, 0, null, "player:1", "task-1", null, "r2", 0, null, "ev2"), 11));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                new WakeSignal("test.plain", 11, 0, null, "player:2", "task-1", "", "r", 0, null, "ev"), 11));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                new WakeSignal("test.plain", 11, 0, null, "player:1", "task-2", " ", "r", 0, null, "ev"), 11));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                new WakeSignal("test.low", 11, 0, null, "player:1", "task-1", "", "r", 0, null, "ev"), 11));

        var proposals = attention.drainReady(11);
        assertEquals(4, proposals.size());
        Map<String, WakeProposal> byKey = proposals.stream().collect(Collectors.toMap(
                p -> p.getSourceId() + "|" + p.getSubject() + "|" + p.getTaskId(), Function.identity()));
        WakeProposal merged = byKey.get("test.plain|player:1|task-1");
        assertEquals(1, merged.getMergedCount());
        assertEquals(null, merged.getEventId());
        assertEquals("ev2", merged.getEvidence());
        assertEquals("r2", merged.getReason());
        assertEquals(0, byKey.get("test.plain|player:2|task-1").getMergedCount());
        assertEquals(0, byKey.get("test.plain|player:1|task-2").getMergedCount());
        assertEquals(0, byKey.get("test.low|player:1|task-1").getMergedCount());
    }

    @Test
    public void eventIdDedupeIsScopedBySource() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 10, "shared"), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.low", 10, "shared"), 10));
        assertEquals(WakeDecision.MERGED, attention.intake(signal("test.plain", 10, "shared"), 10));
        assertEquals(2, attention.drainReady(10).size());
    }

    @Test
    public void cooldownSuppressesIndependentEventsButStillMergesSameEvent() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.cool", 10, "e1"), 10));
        assertEquals(WakeDecision.SUPPRESSED_COOLDOWN, attention.intake(signal("test.cool", 12, "e2"), 12));
        assertEquals(WakeDecision.MERGED, attention.intake(signal("test.cool", 13, "e1"), 13));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 14, "other-source"), 14));
        assertEquals(WakeDecision.SUPPRESSED_COOLDOWN, attention.intake(signal("test.cool", 19, "e3"), 19));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.cool", 20, "e4"), 20));

        assertEquals(2, attention.count(WakeDecision.SUPPRESSED_COOLDOWN));
        assertEquals(3, attention.activeCount());
        var proposals = attention.drainReady(20);
        assertEquals(3, proposals.size());
        Map<String, WakeProposal> byEvent = proposals.stream()
                .collect(Collectors.toMap(WakeProposal::getEventId, Function.identity()));
        assertEquals(1, byEvent.get("e1").getMergedCount());
        assertEquals(13L, byEvent.get("e1").getUpdatedAtTick());
        assertEquals(33L, byEvent.get("e1").getExpiresTick());
        assertEquals(40L, byEvent.get("e4").getExpiresTick());
    }

    @Test
    public void ordersByPriorityThenEarlierExpiryThenCreation() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.low", 10, "low", 200), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 10, "n1", 150), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.high", 10, "h", 180), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.urgent", 10, "u1", 120), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 10, "n2", 100), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.urgent", 11, "u2", 110), 11));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.urgent", 11, "u3", 120), 11));

        var ordered = attention.drainReady(11).stream().map(WakeProposal::getEventId).toList();
        assertEquals(List.of("u2", "u1", "u3", "h", "n2", "n1", "low"), ordered);
    }

    @Test
    public void prunesExpiredCandidatesAndAllowsRebornEvent() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 10, "soon", 15), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 10, "later", 20), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 15, "trigger", 100), 15));
        assertEquals(1, attention.expiredCount());
        assertEquals(2, attention.activeCount());

        var kept = attention.drainReady(20);
        assertEquals(1, kept.size());
        assertEquals("trigger", kept.get(0).getEventId());
        assertEquals(2, attention.expiredCount());

        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 25, "reborn", 30), 25));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 30, "reborn", 60), 30));
        assertEquals(3, attention.expiredCount());
        var renewed = attention.drainReady(30);
        assertEquals(1, renewed.size());
        assertEquals("reborn", renewed.get(0).getEventId());
        assertEquals(0, renewed.get(0).getMergedCount());
        assertEquals(30L, renewed.get(0).getCreatedAtTick());
        assertEquals(60L, renewed.get(0).getExpiresTick());
    }

    @Test
    public void revokeMatchesSourceSubjectTaskAndEventCriteria() {
        WakeAttention attention = bound();
        attention.intake(signal("test.plain", 10, "e1", 100, "s1", "t1", "test.plain"), 10);
        attention.intake(signal("test.plain", 10, "e2", 100, "s1", "t2", "test.plain"), 10);
        attention.intake(signal("test.low", 10, "e3", 100, "s2", "t1", "test.low"), 10);
        attention.intake(signal("test.low", 10, "e3b", 100, "s2", "t1", "test.low"), 10);
        assertEquals(4, attention.activeCount());

        assertEquals(0, attention.revoke(null, null, null, null));
        assertEquals(0, attention.revoke((String) null, null, null));
        assertEquals(1, attention.revoke("test.plain", "s1", "t1"));
        assertEquals(3, attention.activeCount());
        assertEquals(1, attention.revokeEvent("test.low", "e3"));
        assertEquals(2, attention.activeCount());
        assertEquals(0, attention.revokeEvent("missing"));
        assertEquals(1, attention.revoke("test.plain", null, null));
        assertEquals(1, attention.activeCount());
        assertEquals(1, attention.revoke("test.low", null, null, null));
        assertEquals(0, attention.activeCount());
        assertEquals(4, attention.revokedCount());
        assertTrue(attention.drainReady(10).isEmpty());

        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 11, "e1", 100), 11));
        var proposal = attention.drainReady(11).get(0);
        assertEquals(0, proposal.getMergedCount());
    }

    @Test
    public void boundsActiveProposalsWhileStillMergingExisting() {
        WakeAttention attention = new WakeAttention(registry, 2, 40);
        attention.setScope(OVERWORLD, 7);
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 10, "e1"), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 10, "e2"), 10));
        assertEquals(WakeDecision.DROPPED_PROPOSAL_LIMIT,
                attention.intake(signal("test.plain", 10, "e3"), 10));
        assertEquals(2, attention.activeCount());
        assertEquals(1, attention.count(WakeDecision.DROPPED_PROPOSAL_LIMIT));

        assertEquals(WakeDecision.MERGED, attention.intake(signal("test.plain", 11, "e1"), 11));
        var proposals = attention.drainReady(11);
        assertEquals(2, proposals.size());
        assertEquals(List.of("e2", "e1"),
                proposals.stream().map(WakeProposal::getEventId).toList());
        assertEquals(1, proposals.get(1).getMergedCount());

        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 12, "e3"), 12));
        assertEquals(1, attention.drainReady(12).size());
    }

    @Test
    public void appliesSourceTtlExplicitExpiryPriorityOverrideAndEvidenceBound() {
        WakeAttention attention = bound();
        AttentionSignalBuilder builder = new AttentionSignalBuilder();
        String longEvidence = "x".repeat(WakeLimits.MAX_EVIDENCE_LENGTH + 25);

        assertEquals(WakeDecision.ACCEPTED, attention.intake(builder.make("test.short", 10, "ttl-default"), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                new AttentionSignalBuilder().evidence(longEvidence).make("test.plain", 10, "runtime-default"), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                new AttentionSignalBuilder().expires(99).make("test.short", 10, "explicit-expiry"), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                builder.make("test.urgent", 10, "urgent-default"), 10));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                new AttentionSignalBuilder().priority(WakePriority.LOW)
                        .make("test.urgent", 10, "priority-override"), 10));

        Map<String, WakeProposal> byEvent = attention.drainReady(10).stream()
                .collect(Collectors.toMap(WakeProposal::getEventId, Function.identity()));
        assertEquals(5, byEvent.size());
        assertEquals(15L, byEvent.get("ttl-default").getExpiresTick());
        assertEquals(50L, byEvent.get("runtime-default").getExpiresTick());
        assertEquals(WakeLimits.MAX_EVIDENCE_LENGTH, byEvent.get("runtime-default").getEvidence().length());
        assertEquals(99L, byEvent.get("explicit-expiry").getExpiresTick());
        assertEquals(WakePriority.URGENT, byEvent.get("urgent-default").getPriority());
        assertEquals(WakePriority.LOW, byEvent.get("priority-override").getPriority());
    }

    @Test
    public void setScopeClearsStateAndRejectsOldScopeSignals() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.cool", 10, "e1"), 10));
        assertEquals(1, attention.activeCount());

        attention.setScope(NETHER, 8);
        assertEquals(0, attention.activeCount());
        assertEquals(NETHER, attention.scopeDimension());
        assertEquals(8L, attention.scopeBindingGeneration());
        assertTrue(attention.drainReady(10).isEmpty());

        WakeSignal oldDimension = signal("test.cool", 11, "e2");
        oldDimension.setDimensionKey(OVERWORLD);
        oldDimension.setBindingGeneration(7);
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(oldDimension, 11));
        WakeSignal oldGeneration = signal("test.cool", 11, "e3");
        oldGeneration.setBindingGeneration(7);
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(oldGeneration, 11));
        assertEquals(WakeDecision.REJECTED_STALE, attention.intake(signal("test.cool", 9, "old-tick"), 11));

        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.cool", 11, "e4"), 11));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 11, "e5"), 11));
        Map<String, WakeProposal> byEvent = attention.drainReady(11).stream()
                .collect(Collectors.toMap(WakeProposal::getEventId, Function.identity()));
        assertEquals(NETHER, byEvent.get("e4").getDimensionKey());
        assertEquals(8L, byEvent.get("e4").getBindingGeneration());
        assertEquals(NETHER, byEvent.get("e5").getDimensionKey());
        assertEquals(8L, byEvent.get("e5").getBindingGeneration());

        attention.setScope(null, 5);
        assertFalse(attention.isBound());
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(signal("test.plain", 12, "e6"), 12));
    }

    @Test
    public void rejectsOldTicksAfterClockAdvances() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 20, "e1"), 20));
        assertEquals(WakeDecision.REJECTED_STALE, attention.intake(signal("test.plain", 19, "e2"), 20));
        assertTrue(attention.drainReady(20).size() == 1);
        assertTrue(attention.drainReady(25).isEmpty());
        assertEquals(WakeDecision.REJECTED_STALE, attention.intake(signal("test.plain", 24, "e3"), 25));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 25, "e4"), 25));
        assertEquals(WakeDecision.REJECTED_STALE, attention.intake(signal("test.plain", 24, "e5"), 24));
    }

    @Test
    public void resetClearsCandidatesCooldownsScopeClockAndCounters() {
        WakeAttention attention = bound();
        attention.intake(signal("test.cool", 10, "e1"), 10);
        attention.intake(signal("test.cool", 11, "e2"), 11);
        assertEquals(1, attention.count(WakeDecision.SUPPRESSED_COOLDOWN));
        attention.revoke("test.cool", null, null);
        assertEquals(1, attention.revokedCount());

        attention.reset();
        assertEquals(0, attention.activeCount());
        assertEquals(0, attention.expiredCount());
        assertEquals(0, attention.revokedCount());
        assertEquals(-1L, attention.lastTick());
        assertFalse(attention.isBound());
        for (WakeDecision decision : WakeDecision.values()) {
            assertEquals(0, attention.count(decision));
        }
        assertTrue(attention.decisionCounts().values().stream().allMatch(value -> value == 0));
        assertTrue(attention.drainReady(0).isEmpty());
        assertEquals(WakeDecision.REJECTED_SCOPE, attention.intake(signal("test.plain", 0, "e"), 0));
    }

    @Test
    public void fakeClockSequenceMergesSuppressesPrunesAndEmitsOnce() {
        WakeAttention attention = bound();
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.cool", 100, "c1"), 100));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(
                signal("test.plain", 100, "p1", 105), 100));
        var first = attention.drainReady(100);
        assertEquals(List.of("p1", "c1"), first.stream().map(WakeProposal::getEventId).toList());

        assertEquals(WakeDecision.SUPPRESSED_COOLDOWN, attention.intake(signal("test.cool", 102, "c2"), 102));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 102, "p2", 110), 102));
        assertEquals(1, attention.drainReady(102).size());
        assertTrue(attention.drainReady(104).isEmpty());

        assertEquals(WakeDecision.REJECTED_STALE, attention.intake(signal("test.plain", 110, "p3", 110), 110));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 110, "p3", 115), 110));
        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.cool", 110, "c3"), 110));
        assertEquals(2, attention.drainReady(110).size());

        assertEquals(WakeDecision.ACCEPTED, attention.intake(signal("test.plain", 122, "p5", 125), 122));
        assertEquals(1, attention.activeCount());
        assertTrue(attention.drainReady(125).isEmpty());
        assertEquals(1, attention.expiredCount());
        assertEquals(1, attention.count(WakeDecision.SUPPRESSED_COOLDOWN));
        assertEquals(6, attention.count(WakeDecision.ACCEPTED));
        assertEquals(1, attention.count(WakeDecision.REJECTED_STALE));
    }

    private static WakeSignal signal(String sourceId, long serverTick, String eventId) {
        return new WakeSignal(sourceId, serverTick, 0, null, null, null, eventId, "reason", 0, null, "evidence");
    }

    private static WakeSignal signal(String sourceId, long serverTick, String eventId, long expiresTick) {
        return new WakeSignal(sourceId, serverTick, 0, null, null, null, eventId, "reason", expiresTick, null,
                "evidence");
    }

    private static WakeSignal signal(String sourceId, long serverTick, String eventId, long expiresTick,
            String subject, String taskId, String reason) {
        return new WakeSignal(sourceId, serverTick, 0, null, subject, taskId, eventId, reason, expiresTick, null,
                "evidence");
    }

    private static final class AttentionSignalBuilder {
        private String subject;
        private String taskId;
        private long expiresTick;
        private WakePriority priority;
        private String evidence = "evidence";

        AttentionSignalBuilder subject(String value) {
            this.subject = value;
            return this;
        }

        AttentionSignalBuilder task(String value) {
            this.taskId = value;
            return this;
        }

        AttentionSignalBuilder expires(long value) {
            this.expiresTick = value;
            return this;
        }

        AttentionSignalBuilder priority(WakePriority value) {
            this.priority = value;
            return this;
        }

        AttentionSignalBuilder evidence(String value) {
            this.evidence = value;
            return this;
        }

        WakeSignal make(String sourceId, long serverTick, String eventId) {
            return new WakeSignal(sourceId, serverTick, 0, null, subject, taskId, eventId, "reason",
                    expiresTick, priority, evidence);
        }
    }
}
