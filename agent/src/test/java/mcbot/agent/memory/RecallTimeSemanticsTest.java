package mcbot.agent.memory;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import mcbot.agent.memory.domain.ImpressionProvenance;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.agent.memory.enums.UsageMode;
import org.junit.Test;

public class RecallTimeSemanticsTest extends AgentTest {
    private static final long EPOCH_NOW = 1_800_000_000_000L;
    private static final long DECAY_MILLIS = 7L * 24 * 60 * 60 * 1000;
    private static final Set<String> QUERY = Set.of("火柴");

    @Test
    public void parsePlayerRecordedAtAcceptsEpochMillisAndIsoInstant() {
        long epoch = 1_700_000_000_123L;
        assertEquals(epoch, RecallTimeSemantics.parsePlayerRecordedAt(Long.toString(epoch)));
        String iso = Instant.ofEpochMilli(epoch).toString();
        assertEquals(epoch, RecallTimeSemantics.parsePlayerRecordedAt(iso));
    }

    @Test
    public void parsePlayerRecordedAtRejectsBlankAndGarbageWithoutWallClockFallback() {
        assertEquals(RecallTimeSemantics.UNRESOLVED_NOW_MILLIS, RecallTimeSemantics.parsePlayerRecordedAt(null));
        assertEquals(RecallTimeSemantics.UNRESOLVED_NOW_MILLIS, RecallTimeSemantics.parsePlayerRecordedAt(""));
        assertEquals(RecallTimeSemantics.UNRESOLVED_NOW_MILLIS, RecallTimeSemantics.parsePlayerRecordedAt("not-a-time"));
    }

    @Test
    public void serverTickObservedAtWithEpochNowSkipsAgeDecay() {
        var impression = observationLike(12_000L, Map.of("clock", "server_tick"));
        UsageMode usage = UsageMode.REQUIRES_VERIFICATION;
        double score = RecallCandidateScorer.scoreImpression(impression, QUERY, EPOCH_NOW, usage);
        assertEquals(8.0, score, 0.001);
    }

    @Test
    public void epochObservedAtAppliesDecayAtSevenDaysAndOneMillisecond() {
        long now = 2_000_000_000_000L;
        var atBoundary = epochImpression(now - DECAY_MILLIS, "火柴营地");
        var pastBoundary = epochImpression(now - DECAY_MILLIS - 1L, "火柴营地");
        UsageMode usage = UsageMode.REQUIRES_VERIFICATION;
        double base = 8.0;
        assertEquals(base * 0.85, RecallCandidateScorer.scoreImpression(atBoundary, QUERY, now, usage), 0.001);
        assertEquals(base * 0.85, RecallCandidateScorer.scoreImpression(pastBoundary, QUERY, now, usage), 0.001);
    }

    @Test
    public void skipsDecayForZeroTickMissingClockFutureObserved() {
        UsageMode usage = UsageMode.REQUIRES_VERIFICATION;
        long now = EPOCH_NOW;
        double base = RecallCandidateScorer.scoreImpression(
                observationLike(0L, Map.of("clock", "server_tick")), QUERY, now, usage);
        assertEquals(8.0, base, 0.001);

        double missingClock = RecallCandidateScorer.scoreImpression(
                observationLike(now - DECAY_MILLIS * 2, null), QUERY, now, usage);
        assertEquals(8.0, missingClock, 0.001);

        double future = RecallCandidateScorer.scoreImpression(
                epochImpression(now + 60_000L, "火柴营地"), QUERY, now, usage);
        assertEquals(8.0, future, 0.001);
    }

    @Test
    public void identityOnlyWorldStateStillRequiresVerificationAtRuntime() {
        var impression = observationLike(12_000L, Map.of("clock", "server_tick"));
        UsageMode usage = RecallCandidateScorer.runtimeUsage(impression, EPOCH_NOW);
        assertEquals(UsageMode.REQUIRES_VERIFICATION, usage);
    }

    @Test
    public void rankingOnlyShiftsWhenLegitimateEpochDecayApplies() {
        long now = 3_000_000_000_000L;
        var freshEpoch = epochImpression(now - 60_000L, "火柴营地");
        var staleEpoch = epochImpression(now - DECAY_MILLIS - 1L, "火柴营地");
        var tickOnly = observationLike(500L, Map.of("clock", "server_tick"));
        UsageMode usage = UsageMode.REQUIRES_VERIFICATION;

        double freshScore = RecallCandidateScorer.scoreImpression(freshEpoch, QUERY, now, usage);
        double staleScore = RecallCandidateScorer.scoreImpression(staleEpoch, QUERY, now, usage);
        double tickScore = RecallCandidateScorer.scoreImpression(tickOnly, QUERY, now, usage);

        assertTrue(staleScore < freshScore);
        assertEquals(freshScore, tickScore, 0.001);
        assertFalse(RecallTimeSemantics.mayApplyAgeDecay(tickOnly, now));
        assertTrue(RecallTimeSemantics.mayApplyAgeDecay(staleEpoch, now));
    }

    private static MemoryImpression observationLike(long observedAt, Map<String, String> structured) {
        return new MemoryImpression(
                "obs-tick",
                "location",
                KnowledgeAttr.WORLD_STATE,
                UsageMode.REQUIRES_VERIFICATION,
                java.util.List.of(new MemorySource(MemorySourceKind.OBSERVATION, null, null, null)),
                EvidenceAvailability.IDENTITY_ONLY,
                new ImpressionProvenance(null, null, null, 1L),
                observedAt,
                "overworld",
                null,
                "火柴营地",
                structured,
                "visual_identity");
    }

    private static MemoryImpression epochImpression(long observedAtEpoch, String text) {
        return new MemoryImpression(
                "obs-epoch",
                "location",
                KnowledgeAttr.WORLD_STATE,
                UsageMode.REQUIRES_VERIFICATION,
                java.util.List.of(new MemorySource(MemorySourceKind.OBSERVATION, null, null, null)),
                EvidenceAvailability.IDENTITY_ONLY,
                new ImpressionProvenance(null, null, null, 1L),
                observedAtEpoch,
                "overworld",
                null,
                text,
                Map.of("clock", RecallTimeSemantics.CLOCK_EPOCH_MS),
                null);
    }
}