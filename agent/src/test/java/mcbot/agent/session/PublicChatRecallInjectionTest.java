package mcbot.agent.session;

import mcbot.agent.AgentTest;

import static mcbot.agent.session.SegmentJournalTest.append;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.agent.context.ChatCompaction;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.context.domain.SegmentSummary.Item;
import mcbot.agent.memory.ChatJournal;
import mcbot.agent.memory.ImpressionStore;
import mcbot.agent.memory.RecallOrchestrator;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.memory.domain.ChatSource;
import mcbot.agent.memory.domain.ImpressionProvenance;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.agent.memory.enums.UsageMode;
import mcbot.agent.protection.ContextProtection;
import mcbot.agent.session.domain.PublicChatFrame;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** M3.4–M3.5 E2E: orchestrated recall into {@code recalled_history}. */
public class PublicChatRecallInjectionTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final UUID DEV = UUID.randomUUID();

    @Test
    public void reentryAfterSessionGenerationBumpStillRecallsArchiveAndImpression() throws Exception {
        var world = temporary.newFolder().toPath();
        String archivePlayerId = "arch-p";
        try (var root = WorkspaceRoot.open(world)) {
            var journal = new ChatJournal(root.transcript());
            var turn = turn(archivePlayerId, "Dev", DEV, "火柴盒基地在东边", "收到");
            var summary = new SegmentSummary(
                    "Dev 提到火柴盒基地",
                    List.of(new Item(archivePlayerId, "player", "location", "火柴盒基地", "火柴盒基地在东边")));
            append(root.transcript(), journal, turn, summary);
            rememberImpression(
                    root,
                    impression("imp-reentry", "火柴盒基地旁的营地", 1L, archivePlayerId),
                    1L);
        }
        try (var root = WorkspaceRoot.open(world)) {
            var protection = new ContextProtection();
            protection.bumpSessionGeneration();
            protection.bumpSessionGeneration();
            assertEquals(2L, protection.sessionGeneration());
            rememberImpression(
                    root,
                    impression("imp-current", "我们常在火柴盒基地会合", 2L, null),
                    2L);
            var session = new PublicChatSession(root.transcript(), null, protection);
            PublicChatFrame frame = session.begin(input("还记得火柴盒基地吗？"));
            assertTrue(frame.getRecalledHistory().contains(archivePlayerId));
            assertTrue(frame.getRecalledHistory().contains("imp-current"));
            var diag = session.lastRecallDiagnostics();
            assertNotNull(diag);
            assertTrue(diag.getSelectedChat() >= 1);
            assertTrue(diag.getSelectedImpression() >= 1);
        }
    }

    @Test
    public void orchestratorCollectsPersistedImpressionCandidates() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            rememberImpression(
                    root,
                    impression("imp-zh", "火柴盒基地旁的营地", 0L, null),
                    0L);
            var journal = new ChatJournal(root.transcript());
            journal.restore();
            assertEquals(1, journal.impressions(0).size());
            var current = new PublicChatLine(
                    "c", "1700000000000", "Dev", "<Dev> 还记得火柴盒基地吗？", DEV);
            var pool = RecallOrchestrator.candidates(
                    journal, current, 0L, new RecallParam(current, 1024, ConversationWindow::estimateTokens));
            assertFalse(pool.isEmpty());
            var request = input("还记得火柴盒基地吗？");
            var budget = new ChatCompaction(request, ChatConfig.DEFAULTS);
            var player = new PublicChatLine("c", "1700000000000", "Dev", request.getStampedLine(), DEV);
            assertNotNull(budget.recallBudget(player, "", List.of(), 0));
        }
    }

    @Test
    public void chineseQuerySurfacesMatchingImpressionInSessionRecall() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            seedArchive(root);
            rememberImpression(
                    root,
                    impression("imp-zh", "火柴盒基地旁的营地", 0L, null),
                    0L);
            PublicChatFrame frame = new PublicChatSession(root.transcript()).begin(input("还记得火柴盒基地吗？"));
            assertTrue(frame.getRecalledHistory().contains("imp-zh"));
            assertTrue(frame.getRecalledHistory().contains("火柴盒"));
        }
    }

    @Test
    public void staleObservationRecalledAsRequiresVerificationNotFact() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            seedArchive(root);
            var impression = new MemoryImpression(
                    "imp-stale",
                    "location",
                    KnowledgeAttr.WORLD_STATE,
                    UsageMode.CLUE,
                    List.of(new MemorySource(
                            MemorySourceKind.OBSERVATION,
                            null,
                            null,
                            new mcbot.agent.memory.domain.ObservationSource(
                                    "h_" + "b".repeat(64),
                                    0L,
                                    "sample-stale",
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
                    "远处像火柴盒基地",
                    Map.of("label", "火柴盒"),
                    null);
            rememberImpression(root, impression, 0L);
            var frame = new PublicChatSession(root.transcript()).begin(input("火柴盒基地在哪？"));
            assertTrue(frame.getRecalledHistory().contains("imp-stale"));
            var row = JsonParser.parseString(frame.getRecalledHistory()).getAsJsonArray().get(0).getAsJsonObject();
            assertEquals("impression", row.get("kind").getAsString());
            assertEquals("requiresVerification", row.get("usage_mode").getAsString());
            assertFalse(row.has("instruction"));
        }
    }

    @Test
    public void correctedFactInVisibleTurnExcludesOverlappingRecall() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            var corrected = turn("p-corrected", "Dev", DEV, "基地改到西边了", "收到");
            var summary = new SegmentSummary(
                    "纠正",
                    List.of(new Item("p-corrected", "player", "location", "基地", "基地改到西边了")));
            var user = corrected.getPlayer();
            store.appendPublic(
                    new mcbot.agent.context.domain.Message(
                            user.getUuid(),
                            "user",
                            List.of(new mcbot.agent.context.domain.TextBlock(
                                    "<" + user.getSender() + "> " + user.getText()))),
                    user.getPlayerUuid());
            var reply = corrected.getAssistant();
            store.appendPublic(new mcbot.agent.context.domain.Message(
                    reply.getUuid(), "assistant", List.of(new mcbot.agent.context.domain.TextBlock(reply.getText()))));
            long size = store.size();
            var checkpoint = new mcbot.agent.memory.domain.ChatCheckpoint(
                    size,
                    ChatJournal.digest(store.boundary(size)),
                    journal.lastId(),
                    "",
                    List.of(corrected),
                    List.of());
            journal.archive(List.of(corrected), checkpoint, summary);
            rememberImpression(
                    root,
                    impression("imp-overlap", "基地改到西边了", 0L, "p-corrected"),
                    0L);
            var session = new PublicChatSession(root.transcript());
            PublicChatFrame frame = session.begin(input("基地在哪"));
            assertFalse(frame.getRecalledHistory().contains("imp-overlap"));
            assertFalse(frame.getRecalledHistory().contains("p-corrected"));
            assertTrue(session.lastRecallDiagnostics().getDroppedContextOverlap() >= 1);
        }
    }

    @Test
    public void tightRecallBudgetYieldsEmptyRecalledHistory() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var journal = new ChatJournal(root.transcript());
            var old = turn("old", "Dev", DEV, "仓库很深", "");
            append(
                    root.transcript(),
                    journal,
                    old,
                    new SegmentSummary(
                            "仓库",
                            List.of(new Item("old", "player", "fact", "仓库", "仓库很深"))));
            rememberImpression(root, impression("imp-tight", "仓库很深", 0L, "old"), 0L);
            var session = new PublicChatSession(root.transcript());
            var wide = input("你好");
            for (int i = 0; i < 6; i++) {
                PublicChatFrame round = session.begin(wide);
                session.accept(round, "你好呀");
            }
            var visible = java.util.Collections.nCopies(6, turn("recent", "Dev", DEV, "你好", "你好呀"));
            var request = new PublicChatInput("<Dev> 仓库", 50, ConversationWindow::estimateTokens, null, () -> false);
            request.setPlayerUuid(DEV);
            request.setHistoryChars(10_000);
            request.setHistoryEntries(64);
            request.setCompactionTokens(32_000);
            var budget = new ChatCompaction(request, ChatConfig.DEFAULTS);
            assertNull(budget.recallBudget(
                    new PublicChatLine("cur", "time", "Dev", "仓库", DEV), "", visible, 0));
            PublicChatFrame frame = session.begin(request);
            assertEquals("", frame.getRecalledHistory());
        }
    }

    @Test
    public void modelEnvelopeContainsMergedRecalledHistoryShape() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var journal = new ChatJournal(root.transcript());
            var archived = turn("msg-arch", "Dev", DEV, "火柴盒基地在东边", "");
            append(
                    root.transcript(),
                    journal,
                    archived,
                    new SegmentSummary(
                            "火柴盒",
                            List.of(new Item("msg-arch", "player", "location", "火柴盒", "火柴盒基地在东边"))));
            var session = new PublicChatSession(root.transcript());
            PublicChatFrame frame = session.begin(input("火柴盒基地"));
            String envelope = PublicChatProjection.current(frame.getCurrent(), "", frame.getRecalledHistory(), null)
                    .getContent();
            JsonObject row = JsonParser.parseString(envelope).getAsJsonObject();
            assertTrue(row.has("recalled_history"));
            var history = row.getAsJsonArray("recalled_history");
            boolean sawChat = false;
            boolean sawImpression = false;
            for (var element : history) {
                JsonObject item = element.getAsJsonObject();
                if (item.has("message_id")) {
                    sawChat = true;
                    assertEquals("msg-arch", item.get("message_id").getAsString());
                }
                if ("impression".equals(item.has("kind") ? item.get("kind").getAsString() : "")) {
                    sawImpression = true;
                    assertTrue(item.get("impression_id").getAsString().endsWith(":0"));
                }
            }
            assertTrue(sawChat);
            assertTrue(sawImpression);
        }
    }

    private static void rememberImpression(WorkspaceRoot root, MemoryImpression impression, long generation)
            throws IOException {
        var store = new ImpressionStore(root.transcript().chatFiles());
        store.restore();
        var provenance = impression.getProvenance();
        if (provenance == null || !generationEquals(provenance.getSessionGeneration(), generation)) {
            impression = new MemoryImpression(
                    impression.getImpressionId(),
                    impression.getContentKind(),
                    impression.getKnowledgeAttr(),
                    impression.getUsageMode(),
                    impression.getSources(),
                    impression.getEvidenceAvailability(),
                    new ImpressionProvenance(
                            provenance == null ? null : provenance.getArchiveId(),
                            provenance == null ? null : provenance.getBoundary(),
                            provenance == null ? null : provenance.getRevision(),
                            generation),
                    impression.getObservedAt(),
                    impression.getRegion(),
                    impression.getLastVerifiedAt(),
                    impression.getText(),
                    impression.getStructured(),
                    impression.getRetentionReason());
        }
        assertTrue(store.remember(impression));
    }

    private static boolean generationEquals(Long left, long right) {
        return left != null && left == right;
    }

    private static void seedArchive(WorkspaceRoot root) throws IOException {
        var journal = new ChatJournal(root.transcript());
        append(root.transcript(), journal, turn("seed", "Dev", DEV, "seed", ""), null);
    }

    private static MemoryImpression impression(String id, String text, long generation, String chatEventId) {
        String eventId = chatEventId == null ? "src-" + id : chatEventId;
        MemorySource source = new MemorySource(
                MemorySourceKind.CHAT, new ChatSource(null, eventId, DEV, "Dev"), null, null);
        return new MemoryImpression(
                id,
                "location",
                KnowledgeAttr.HISTORICAL,
                UsageMode.CLUE,
                List.of(source),
                EvidenceAvailability.RETRIEVABLE,
                new ImpressionProvenance(null, null, null, generation),
                100L,
                null,
                null,
                text,
                null,
                null);
    }

    private static PublicChatInput input(String text) {
        var request = new PublicChatInput("<Dev> " + text, 32_000, ConversationWindow::estimateTokens, null, () -> false);
        request.setPlayerUuid(DEV);
        request.setHistoryChars(32_000);
        request.setHistoryEntries(64);
        request.setCompactionTokens(32_000);
        return request;
    }

    private static PublicChatTurn turn(String id, String name, UUID uuid, String user, String assistant) {
        return new PublicChatTurn(
                new PublicChatLine(id, "1700000000000", name, user, uuid),
                new PublicChatLine("a" + id, "1700000000001", null, assistant),
                assistant.isEmpty());
    }
}