package mcbot.agent.memory;

import mcbot.agent.AgentTest;

import static mcbot.agent.context.constant.ChatLimits.MAX_RECALL_TOKENS;
import static mcbot.agent.context.constant.ChatLimits.RECALL_ITEMS;
import static mcbot.agent.memory.SegmentIndex.terms;
import static mcbot.agent.memory.constant.MemoryLimits.QUERY_TERMS;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.context.domain.SegmentSummary.Item;
import mcbot.agent.memory.domain.ChatSource;
import mcbot.agent.memory.domain.ImpressionProvenance;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.domain.RecallCandidate;
import mcbot.agent.memory.domain.RecallSelection;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.agent.memory.enums.RecallSource;
import mcbot.agent.memory.enums.UsageMode;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class RecallOrchestratorTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private static final String ARCHIVE = "h_" + "a".repeat(64);

    private static final PublicChatLine PLAYER =
            new PublicChatLine("cur", "1700000000000", "Dev", "还记得火柴盒基地吗？");

    @Test
    public void impressionMatchesChineseQueryTerms() {
        var impression = locationImpression("imp-base", "火柴盒基地旁的营地", 7L);
        var query = terms(PLAYER.getText().toLowerCase(Locale.ROOT), QUERY_TERMS);
        assertTrue(ImpressionRecallMatch.overlapTerms(query, impression) > 0);
    }

    @Test
    public void dedupKeepsHigherMarginalScoreForSameKey() {
        var turn = new PublicChatTurn(PLAYER, new PublicChatLine("a", "t", null, ""), false);
        var item = new Item("cur", "player", "location", "基地", "火柴盒基地");
        var low = RecallCandidateMapping.chat(PLAYER, new RecallHit("h1", turn, item, null), 4.0, 100);
        var high = RecallCandidateMapping.chat(PLAYER, new RecallHit("h2", turn, item, null), 20.0, 100);
        RecallSelection picked = RecallOrchestrator.select(List.of(low, high), budget(1024), Set.of(), Set.of());
        assertEquals(1, picked.getChatHits().size());
        assertEquals("h2", picked.getChatHits().get(0).getArchiveId());
        assertTrue(picked.getDiagnostics().getDroppedDedup() >= 1);
    }

    @Test
    public void knapsackRespectsItemCapAndTokenBudget() {
        List<RecallCandidate> pool = new ArrayList<>();
        var turn = new PublicChatTurn(PLAYER, new PublicChatLine("a", "t", null, ""), false);
        for (int i = 0; i < 6; i++) {
            var item = new Item("cur", "player", "fact", "t" + i, "fact" + i);
            pool.add(RecallCandidateMapping.chat(
                    PLAYER, new RecallHit("arch" + i, turn, item, null), 100.0 - i, 200));
        }
        RecallSelection picked = RecallOrchestrator.select(pool, budget(1024), Set.of(), Set.of());
        assertEquals(RECALL_ITEMS, picked.getChatHits().size());
        int totalTokens = picked.getChatHits().size() * 200;
        assertTrue(totalTokens <= 1024);
        assertTrue(totalTokens <= MAX_RECALL_TOKENS);
    }

    @Test
    public void excludesCandidateWhenEventAlreadyInContext() {
        var turn = new PublicChatTurn(
                new PublicChatLine("p-old", "t", "Dev", "旧承诺"),
                new PublicChatLine("a-old", "t2", null, ""),
                false);
        var item = new Item("p-old", "player", "commitment", "营地", "火柴盒基地");
        var candidate = RecallCandidateMapping.chat(PLAYER, new RecallHit("arch", turn, item, null), 50.0, 50);
        RecallSelection picked = RecallOrchestrator.select(List.of(candidate), budget(1024), Set.of("p-old"), Set.of());
        assertTrue(picked.getChatHits().isEmpty());
        assertEquals(1, picked.getDiagnostics().getDroppedContextOverlap());
    }

    @Test
    public void impersonatorDoesNotRecallAliceVerifiedQuoteImpression() throws Exception {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        var impression = verifiedQuoteImpression("imp-quote", alice, "Alice", "原话-0");
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            remember(root, impression);
            var journal = new ChatJournal(root.transcript());
            journal.restore();
            var bobLine = new PublicChatLine("cur", "1700000000000", "Alice", "原话是什么", bob);
            var pool = RecallOrchestrator.candidates(
                    journal, bobLine, 1L, new RecallParam(bobLine, 1024, ConversationWindow::estimateTokens));
            assertTrue(pool.stream().noneMatch(row -> "imp-quote".equals(row.getImpression().getImpressionId())));
        }
    }

    @Test
    public void aliceRenameStillRecallsOwnVerifiedQuoteImpression() throws Exception {
        UUID alice = UUID.randomUUID();
        var impression = verifiedQuoteImpression("imp-own", alice, "Alice", "原话-0");
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            remember(root, impression);
            var journal = new ChatJournal(root.transcript());
            journal.restore();
            var current = new PublicChatLine("cur", "1700000000000", "Renamed", "原话是什么", alice);
            var pool = RecallOrchestrator.candidates(
                    journal, current, 1L, new RecallParam(current, 1024, ConversationWindow::estimateTokens));
            assertTrue(pool.stream().anyMatch(row -> "imp-own".equals(row.getImpression().getImpressionId())));
        }
    }

    @Test
    public void multiChatSourceImpressionBlockedWhenSecondSourceImpersonates() throws Exception {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        var impression = new MemoryImpression(
                "imp-mixed",
                "fact",
                KnowledgeAttr.HISTORICAL,
                UsageMode.CLUE,
                List.of(
                        new MemorySource(
                                MemorySourceKind.CHAT,
                                new ChatSource(ARCHIVE, "evt-a", alice, "Alice"),
                                null,
                                null),
                        new MemorySource(
                                MemorySourceKind.CHAT,
                                new ChatSource(ARCHIVE, "evt-b", bob, "Alice"),
                                null,
                                null)),
                EvidenceAvailability.RETRIEVABLE,
                new ImpressionProvenance(null, null, null, 1L),
                100L,
                null,
                null,
                "原话-0",
                Map.of("speaker", "player"),
                "verified_quote");
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            remember(root, impression);
            var journal = new ChatJournal(root.transcript());
            journal.restore();
            var bobLine = new PublicChatLine("cur", "1700000000000", "Alice", "原话是什么", bob);
            var pool = RecallOrchestrator.candidates(
                    journal, bobLine, 1L, new RecallParam(bobLine, 1024, ConversationWindow::estimateTokens));
            assertTrue(pool.stream().noneMatch(row -> "imp-mixed".equals(row.getImpression().getImpressionId())));
        }
    }

    @Test
    public void unknownChatSpeakerLocationImpressionNotRecalled() throws Exception {
        var impression = locationImpression("imp-loc-unknown", "火柴盒基地旁的营地", 7L);
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            remember(root, impression);
            var journal = new ChatJournal(root.transcript());
            journal.restore();
            var pool = RecallOrchestrator.candidates(
                    journal, PLAYER, 0L, new RecallParam(PLAYER, 1024, ConversationWindow::estimateTokens));
            assertTrue(pool.stream().noneMatch(row -> "imp-loc-unknown".equals(row.getImpression().getImpressionId())));
        }
    }

    @Test
    public void resolvedPublicLocationChatImpressionStillRecalled() throws Exception {
        UUID dev = UUID.randomUUID();
        var impression = new MemoryImpression(
                "imp-loc-resolved",
                "location",
                KnowledgeAttr.HISTORICAL,
                UsageMode.CLUE,
                List.of(new MemorySource(
                        MemorySourceKind.CHAT,
                        new ChatSource(ARCHIVE, "evt-loc", dev, "Dev"),
                        null,
                        null)),
                EvidenceAvailability.RETRIEVABLE,
                new ImpressionProvenance(null, null, null, 8L),
                100L,
                null,
                null,
                "火柴盒基地旁的营地",
                null,
                null);
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            remember(root, impression);
            var journal = new ChatJournal(root.transcript());
            journal.restore();
            var pool = RecallOrchestrator.candidates(
                    journal, PLAYER, 0L, new RecallParam(PLAYER, 1024, ConversationWindow::estimateTokens));
            assertTrue(pool.stream().anyMatch(row -> "imp-loc-resolved".equals(row.getImpression().getImpressionId())));
        }
    }

    @Test
    public void observationImpressionNotBlockedByChatImpersonationGate() throws Exception {
        UUID bob = UUID.randomUUID();
        var observation = new MemoryImpression(
                "imp-obs",
                "location",
                KnowledgeAttr.WORLD_STATE,
                UsageMode.REQUIRES_VERIFICATION,
                List.of(new MemorySource(
                        MemorySourceKind.OBSERVATION,
                        null,
                        null,
                        new mcbot.agent.memory.domain.ObservationSource(
                                ARCHIVE,
                                0L,
                                "sample-1",
                                new mcbot.agent.memory.domain.ObservationInformationKey(
                                        "world", UUID.randomUUID(), "POSITION", "SELF"),
                                1L,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null))),
                EvidenceAvailability.IDENTITY_ONLY,
                new ImpressionProvenance(null, null, null, 0L),
                1L,
                null,
                null,
                "曾观察到火柴盒基地",
                Map.of("clock", "server_tick"),
                "visual_identity");
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            remember(root, observation);
            var journal = new ChatJournal(root.transcript());
            journal.restore();
            var bobLine = new PublicChatLine("cur", "1700000000000", "Alice", "火柴盒基地", bob);
            var pool = RecallOrchestrator.candidates(
                    journal, bobLine, 0L, new RecallParam(bobLine, 1024, ConversationWindow::estimateTokens));
            assertTrue(pool.stream().anyMatch(row -> "imp-obs".equals(row.getImpression().getImpressionId())));
        }
    }

    @Test
    public void impressionRequiresVerificationRetainsUsageHint() {
        var impression = new MemoryImpression(
                "imp-verify",
                "location",
                KnowledgeAttr.WORLD_STATE,
                UsageMode.REQUIRES_VERIFICATION,
                List.of(new MemorySource(
                        MemorySourceKind.OBSERVATION,
                        null,
                        null,
                        null)),
                EvidenceAvailability.IDENTITY_ONLY,
                new ImpressionProvenance(null, null, null, 9L),
                100L,
                null,
                null,
                "远处像火柴盒基地",
                Map.of("label", "火柴盒"),
                null);
        var candidate = RecallCandidateMapping.impression(
                impression, 12.0, 80, UsageMode.REQUIRES_VERIFICATION);
        assertEquals(RecallSource.IMPRESSION_OBSERVATION, candidate.getSource());
        assertEquals("requiresVerification", candidate.getUsageHint());
        RecallSelection picked = RecallOrchestrator.select(List.of(candidate), budget(1024), Set.of(), Set.of());
        assertEquals(1, picked.getImpressions().size());
        assertEquals(UsageMode.REQUIRES_VERIFICATION, picked.getImpressions().get(0).getUsageMode());
    }

    private static RecallParam budget(int maxTokens) {
        return new RecallParam(PLAYER, maxTokens, String::length);
    }

    private static void remember(WorkspaceRoot root, MemoryImpression impression) throws java.io.IOException {
        var store = new ImpressionStore(root.transcript().chatFiles());
        store.restore();
        assertTrue(store.remember(impression));
    }

    private static MemoryImpression verifiedQuoteImpression(
            String id, UUID playerUuid, String display, String quote) {
        return new MemoryImpression(
                id,
                "fact",
                KnowledgeAttr.HISTORICAL,
                UsageMode.CLUE,
                List.of(new MemorySource(
                        MemorySourceKind.CHAT,
                        new ChatSource(ARCHIVE, "evt-" + id, playerUuid, display),
                        null,
                        null)),
                EvidenceAvailability.RETRIEVABLE,
                new ImpressionProvenance(null, null, null, 1L),
                100L,
                null,
                null,
                quote,
                Map.of("speaker", "player"),
                "verified_quote");
    }

    private static MemoryImpression locationImpression(String id, String text, long generation) {
        return new MemoryImpression(
                id,
                "location",
                KnowledgeAttr.HISTORICAL,
                UsageMode.CLUE,
                List.of(new MemorySource(
                        MemorySourceKind.CHAT,
                        new ChatSource(null, UUID.randomUUID().toString()),
                        null,
                        null)),
                EvidenceAvailability.RETRIEVABLE,
                new ImpressionProvenance(null, null, null, generation),
                100L,
                null,
                null,
                text,
                null,
                null);
    }
}