package mcbot.agent.memory;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.memory.constant.ImpressionContentKinds;
import mcbot.agent.memory.domain.ActionSource;
import mcbot.agent.memory.domain.ChatSource;
import mcbot.agent.memory.domain.ImpressionProvenance;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.domain.ObservationInformationKey;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.memory.domain.UsageModeParam;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.agent.memory.enums.UsageMode;
import org.junit.Test;

public class MemoryImpressionTest extends AgentTest {
    private static final String ARCHIVE =
            "h_" + "a".repeat(64);

    @Test
    public void acceptsMultiSourceImpressionAndRoundTripsJson() {
        var impression = sampleImpression(EvidenceAvailability.RETRIEVABLE, UsageMode.CLUE);
        assertTrue(MemoryImpressions.valid(impression));
        String json = MemoryImpressions.encode(impression);
        var decoded = MemoryImpressions.decode(json);
        assertTrue(MemoryImpressions.valid(decoded));
        assertEquals(3, decoded.getSources().size());
        assertTrue(ImpressionTraceability.originSummary(decoded).contains("chat:"));
        assertTrue(ImpressionTraceability.originSummary(decoded).contains("action:"));
        assertTrue(ImpressionTraceability.originSummary(decoded).contains("observation:"));
    }

    @Test
    public void lostEvidenceCannotBeCachedAsFact() {
        var impression = sampleImpression(EvidenceAvailability.LOST, UsageMode.FACT);
        assertFalse(MemoryImpressions.valid(impression));
        var param = usageParam(KnowledgeAttr.WORLD_STATE, EvidenceAvailability.LOST, 0.9, 0.2, 1_000L);
        UsageMode mode = ImpressionUsageModes.compute(param);
        assertNotEquals(UsageMode.FACT, mode);
        assertFalse(ImpressionUsageModes.mayPresentAsFact(mode, EvidenceAvailability.LOST));
    }

    @Test
    public void usageModeFollowsConfidenceVersusTau() {
        double tau = ImpressionUsageModes.tauState(8, 2);
        assertEquals(0.2, tau, 1e-9);
        var highQ = usageParam(KnowledgeAttr.HISTORICAL, EvidenceAvailability.RETRIEVABLE, 0.9, tau, null);
        assertEquals(UsageMode.FACT, ImpressionUsageModes.compute(highQ));
        var lowQ = usageParam(KnowledgeAttr.HISTORICAL, EvidenceAvailability.RETRIEVABLE, 0.1, tau, null);
        assertEquals(UsageMode.CLUE, ImpressionUsageModes.compute(lowQ));
        var worldNeedsVerify =
                usageParam(KnowledgeAttr.WORLD_STATE, EvidenceAvailability.RETRIEVABLE, 0.9, 0.1, null);
        assertEquals(UsageMode.REQUIRES_VERIFICATION, ImpressionUsageModes.compute(worldNeedsVerify));
        worldNeedsVerify = new UsageModeParam(
                KnowledgeAttr.WORLD_STATE,
                null,
                0.9,
                500L,
                0.1,
                EvidenceAvailability.RETRIEVABLE,
                600L,
                200L);
        assertEquals(UsageMode.FACT, ImpressionUsageModes.compute(worldNeedsVerify));
    }

    @Test
    public void segmentSummaryKindsUnchangedAndRejectNovelKinds() {
        assertEquals(
                ImpressionContentKinds.KINDS,
                java.util.Set.of("fact", "location", "commitment", "open", "correction", "retraction"));
        var turns = List.of(turn("p1", "玩家说主城在主世界", "收到"));
        String json = """
                {"summary":"玩家说主城","items":[{"message_id":"p1","source":"player",
                "kind":"provenance","subject":"主城","quote":"主城在主世界"}]}
                """;
        assertNull(SegmentSummaries.parse(json, turns));
        assertFalse(ImpressionContentKinds.KINDS.contains("provenance"));
        assertFalse(ImpressionContentKinds.KINDS.contains("knowledgeAttr"));
    }

    @Test
    public void evidenceRecoveryExplainsLostSamples() {
        var impression = sampleImpression(EvidenceAvailability.LOST, UsageMode.CLUE);
        impression = new MemoryImpression(
                impression.getImpressionId(),
                impression.getContentKind(),
                impression.getKnowledgeAttr(),
                UsageMode.CLUE,
                impression.getSources(),
                EvidenceAvailability.LOST,
                impression.getProvenance(),
                impression.getObservedAt(),
                impression.getRegion(),
                impression.getLastVerifiedAt(),
                impression.getText(),
                impression.getStructured(),
                impression.getRetentionReason());
        assertTrue(MemoryImpressions.valid(impression));
        assertTrue(ImpressionTraceability.evidenceRecovery(impression).contains("lost"));
    }

    private static UsageModeParam usageParam(
            KnowledgeAttr attr, EvidenceAvailability evidence, double q, double tau, Long verifiedAt) {
        return new UsageModeParam(attr, null, q, verifiedAt, tau, evidence, 1_000L, 300_000L);
    }

    private static MemoryImpression sampleImpression(EvidenceAvailability evidence, UsageMode cachedMode) {
        return new MemoryImpression(
                "imp-1",
                "location",
                KnowledgeAttr.WORLD_STATE,
                cachedMode,
                List.of(
                        new MemorySource(
                                MemorySourceKind.CHAT,
                                new ChatSource(ARCHIVE, "event-player-1"),
                                null,
                                null),
                        new MemorySource(
                                MemorySourceKind.ACTION,
                                null,
                                new ActionSource("event-outcome-1", 1),
                                null),
                        new MemorySource(
                                MemorySourceKind.OBSERVATION,
                                null,
                                null,
                                new ObservationSource(
                                        ARCHIVE,
                                        3L,
                                        "sample-9",
                                        new ObservationInformationKey(
                                                "world", UUID.randomUUID(), "POSITION", "SELF"),
                                        800L,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null))),
                evidence,
                new ImpressionProvenance(ARCHIVE, "boundary-hash", 2L, 1L),
                800L,
                "overworld",
                null,
                "主城坐标曾记录在主世界",
                Map.of("y", "64"),
                "建造任务仍依赖该地点");
    }

    private static PublicChatTurn turn(String playerId, String player, String assistant) {
        return new PublicChatTurn(
                new PublicChatLine(playerId, "time", "Dev", player),
                new PublicChatLine("a" + playerId, "time", null, assistant),
                assistant.isEmpty());
    }
}