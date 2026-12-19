package mcbot.agent.session;

import mcbot.agent.AgentTest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.List;
import mcbot.agent.context.RecallProjection;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.memory.domain.ObservationInformationKey;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.memory.domain.ObservationSourceKeys;
import mcbot.agent.protection.ContextProtection;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.memory.ChatJournal;
import mcbot.agent.memory.domain.ChatCheckpoint;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SegmentJournalTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final String JSON = """
            {"summary":"玩家说主城在主世界 80 64 -12","items":[{"message_id":"p1","source":"player",
            "kind":"location","subject":"主城","quote":"主城在主世界 80 64 -12"}]}
            """;

    @Test
    public void requiresVerbatimEvidenceFromTheCurrentSegmentAndNoHiddenFields() {
        var turns = List.of(turn("p1", "主城在主世界 80 64 -12", "收到"));
        assertNotNull(SegmentSummaries.parse(JSON, turns));
        assertNull(SegmentSummaries.parse(JSON + JSON, turns));
        assertNull(SegmentSummaries.parse(JSON.replace("\"items\"", "/*analysis*/\"items\""), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("玩家说", "{隐藏}"), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("p1", "earlier"), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("player", "assistant"), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("主城", "小城"), turns));
        assertNull(SegmentSummaries.parse(JSON.replaceFirst("80", "81"), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("玩家说", "<think>猜测</think>"), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("玩家说", "tool_calls"), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("玩家说", "walk_relative"), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("玩家说", "字".repeat(513)), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("\"items\"", "\"range\":\"1-7\",\"items\""), turns));
        assertNull(SegmentSummaries.parse(JSON.replace("location", "retraction").replace("\"subject\":\"主城\",", ""), turns));
        assertNull(SegmentSummaries.parse("{\"summary\":\"没依据\",\"items\":[]}", turns));
        assertNotNull(SegmentSummaries.parse("{\"summary\":\"仅闲聊\",\"items\":[]}", turns));
        String answer = JSON.replace("player", "assistant").replace("玩家", "助手");
        assertNotNull(SegmentSummaries.parse(answer, List.of(turn("p1", "哪里", "主城在主世界 80 64 -12"))));
        assertNull(SegmentSummaries.parse(answer, List.of(turn("p1", "主城在主世界 80 64 -12", ""))));
    }

    @Test
    public void repairsPendingPageWithoutMovingCursorOrRewritingTheTranscript() throws Exception {
        var world = temporary.newFolder().toPath();
        String first;
        String last;
        var turns = List.of(turn("p1", "主城在主世界 80 64 -12", ""));
        var summary = SegmentSummaries.parse(JSON, turns);
        long size;
        try (var root = WorkspaceRoot.open(world)) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            append(store, journal, turns.get(0), null);
            first = journal.lastId();
            var next = turn("p2", "回头见", "好");
            append(store, journal, next, new SegmentSummary("仅闲聊", List.of()));
            last = journal.lastId();
            assertEquals(first, journal.pendingSummary());
            assertTrue(journal.read(first).get(0).isSilent());
            var wrong = SegmentSummaries.parse(JSON.replace("p1", "p2"), List.of(turn("p2", "主城在主世界 80 64 -12", "")));
            assertNotNull(wrong);
            assertFalse(journal.completeSummary(first, wrong));
            size = store.size();
        }
        try (var root = WorkspaceRoot.open(world)) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            assertEquals(last, journal.restore().getLatestArchive());
            assertEquals(first, journal.pendingSummary());
            assertTrue(journal.completeSummary(first, summary));
            assertNull(journal.pendingSummary());
            assertFalse(journal.completeSummary(first, summary));
            assertEquals(size, store.size());
            assertFalse(store.chatFiles().index().contains("主城"));
            assertEquals(last, journal.restore().getLatestArchive());
            assertEquals(summary, journal.summary(first, journal.read(first)));
            assertEquals("p1", journal.impressions(0).get(0).getSources().get(0).getChat().getEventId());
            assertEquals("仅闲聊", journal.summary(last, journal.read(last)).getSummary());
            store.chatFiles().saveSegment(first, "{}");
            assertNull(journal.summary(first, journal.read(first)));
            assertEquals("", recall(journal, new RecallParam(turn("p3", "主城", "").getPlayer(), 1024, String::length)));
            assertEquals(turns, journal.read(first));
            store.chatFiles().saveArchive(first, "[]");
            assertThrows(IOException.class, () -> journal.read(first));
            assertEquals(4, store.load().size());
        }
    }

    @Test
    public void opaqueCueDedupesAgainstLegacyArchiveKey() throws Exception {
        var world = temporary.newFolder().toPath();
        var input = new PublicChatInput("<Dev> hello", 32000, String::length, null, () -> false);
        var legacyKey = new ObservationInformationKey("overworld", java.util.UUID.randomUUID(), "VISIBILITY", null);
        String scope = ObservationSourceKeys.legacyScope(new ObservationSource(
                null, 5L, "legacy", legacyKey, 1L, null, null, null, "overworld", null, null));
        var opaque = new ObservationSource(
                null,
                5L,
                "opaque",
                null,
                2L,
                scope,
                "hint",
                java.util.Map.of("clock", "server_tick"),
                "overworld",
                "location",
                "visual_identity");
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            var frame = session.begin(input);
            session.stageObservations(frame, List.of(new ObservationSource(
                    null, 5L, "legacy", legacyKey, 1L, null, null, null, "overworld", null, null)));
            session.acceptSilence(frame);
            assertEquals(1, session.impressions().size());
            frame = session.begin(input);
            session.stageObservations(frame, List.of(opaque));
            session.acceptSilence(frame);
            assertEquals(1, session.impressions().size());
        }
    }

    @Test
    public void alternatingLegacyAndOpaqueWritesRestoreSingleImpression() throws Exception {
        var world = temporary.newFolder().toPath();
        var input = new PublicChatInput("<Dev> hello", 32000, String::length, null, () -> false);
        var legacyKey = new ObservationInformationKey("overworld", java.util.UUID.randomUUID(), "VISIBILITY", null);
        String scope = ObservationSourceKeys.legacyScope(new ObservationSource(
                null, 7L, "legacy", legacyKey, 1L, null, null, null, "overworld", null, null));
        var opaque = new ObservationSource(
                null,
                7L,
                "opaque",
                null,
                9L,
                scope,
                "hint",
                java.util.Map.of("clock", "server_tick"),
                "overworld",
                "location",
                "visual_identity");
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            var frame = session.begin(input);
            session.stageObservations(frame, List.of(new ObservationSource(
                    null, 7L, "legacy", legacyKey, 1L, null, null, null, "overworld", null, null)));
            session.acceptSilence(frame);
            frame = session.begin(input);
            session.stageObservations(frame, List.of(opaque));
            session.acceptSilence(frame);
            assertEquals(1, session.impressions().size());
        }
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            assertEquals(1, session.impressions().size());
            var frame = session.begin(input);
            session.stageObservations(frame, List.of(opaque));
            session.acceptSilence(frame);
            assertEquals(1, session.impressions().size());
        }
    }

    @Test public void duplicateSightingsDoNotRewriteMemoryAndResetRetiresTheOldWriter() throws Exception {
        var world = temporary.newFolder().toPath();
        var input = new PublicChatInput("<Dev> hello", 32000, String::length, null, () -> false);
        var subject = new ObservationInformationKey("overworld", java.util.UUID.randomUUID(), "VISIBILITY", null);
        try (var root = WorkspaceRoot.open(world)) {
            var protection = new ContextProtection();
            protection.bumpSessionGeneration();
            var session = new PublicChatSession(root.transcript(), null, protection);
            String first = null;
            for (long tick : new long[]{10, 20}) {
                var frame = session.begin(input);
                session.stageObservations(frame, List.of(new ObservationSource(
                        null, 1L, "s" + tick, subject, tick, null, null, null, null, null, null)));
                session.acceptSilence(frame);
                String saved = root.transcript().chatFiles().impressions();
                if (first == null) first = saved;
                else assertEquals(first, saved);
            }
            assertEquals(1, session.impressions().size());
        }
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            assertEquals(1, session.impressions().size());
            var frame = session.begin(input);
            session.stageObservations(frame, List.of(new ObservationSource(
                    null, 2L, "s30", subject, 30L, null, null, null, null, null, null)));
            session.acceptSilence(frame);
            assertEquals(2, session.impressions().size());
            var old = root.transcript().chatFiles();
            root.archiveContext();
            assertThrows(IOException.class, () -> old.saveImpressions("[]"));
            assertTrue(new PublicChatSession(root.transcript()).impressions().isEmpty());
        }
    }

    @Test public void archivedQuotesUseTheActualSpeakerAndStayInTheirWorld() throws Exception {
        var world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            var journal = new ChatJournal(root.transcript());
            var turn = turn("p1", "哪里", "主城在主世界 80 64 -12");
            append(root.transcript(), journal, turn,
                    SegmentSummaries.parse(JSON.replace("player", "assistant"), List.of(turn)));
            assertEquals(1, journal.impressions(0).size());
            var source = journal.impressions(0).get(0).getSources().get(0).getChat();
            assertEquals("ap1", source.getEventId());
            assertEquals(journal.lastId(), source.getScopeArchiveId());
        }
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            assertEquals(1, session.impressions().size());
            root.archiveContext();
            assertTrue(new PublicChatSession(root.transcript()).impressions().isEmpty());
        }
    }

    @Test
    public void oldIndexRestoresWithoutSummariesAndUntrustedFilesAreSkipped() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            var old = turn("p1", "主城在主世界 80 64 -12", "收到");
            append(store, journal, old, null);
            var files = store.chatFiles();
            var index = JsonParser.parseString(files.index()).getAsJsonObject();
            var payload = index.getAsJsonObject("payload");
            payload.remove("segments");
            index.addProperty("sha256", ChatJournal.digest(payload.toString().getBytes(UTF_8)));
            files.saveIndex(index.toString());
            assertNotNull(journal.restore());
            assertNull(journal.pendingSummary());
            assertEquals(List.of(old), journal.read(journal.lastId()));
            var current = turn("p3", "主城", "").getPlayer();
            assertTrue(recall(journal, new RecallParam(current, 1024, String::length)).contains("主城在主世界"));
            assertEquals(index.toString(), files.index());
            files.saveIndex(index.toString() + "broken");
            assertNull(journal.restore());
            assertNull(journal.lastId());
        }
    }

    private static PublicChatTurn turn(String id, String user, String assistant) {
        return new PublicChatTurn(new PublicChatLine(id, "time", "Dev", user),
                new PublicChatLine("a" + id, "time", null, assistant), assistant.isEmpty());
    }

    static String recall(ChatJournal journal, RecallParam query) throws IOException {
        return RecallProjection.render(query, journal.recall(query.getCurrent()));
    }

    static void append(TranscriptStore store, ChatJournal journal, PublicChatTurn turn,
                       SegmentSummary summary) throws IOException {
        var user = turn.getPlayer();
        store.appendPublic(new Message(user.getUuid(), "user",
                List.of(new TextBlock("<" + user.getSender() + "> " + user.getText()))), user.getPlayerUuid());
        var reply = turn.getAssistant();
        store.appendPublic(new Message(reply.getUuid(), turn.isSilent() ? TranscriptStore.PUBLIC_SILENCE : "assistant",
                turn.isSilent() ? List.of() : List.of(new TextBlock(reply.getText()))));
        long size = store.size();
        var checkpoint = new ChatCheckpoint(size, ChatJournal.digest(store.boundary(size)),
                journal.lastId(), "", List.of(), List.of());
        journal.archive(List.of(turn), checkpoint, summary);
    }
}
