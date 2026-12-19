package mcbot.agent.session;

import mcbot.agent.AgentTest;

import static mcbot.agent.context.constant.ChatLimits.RECALL_ITEMS;
import static mcbot.agent.memory.constant.MemoryLimits.*;
import static mcbot.agent.session.SegmentJournalTest.append;
import static mcbot.agent.session.SegmentJournalTest.recall;
import static org.junit.Assert.*;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import mcbot.agent.context.ChatCompaction;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.RecallProjection;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.context.domain.SegmentSummary.Item;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.memory.ChatJournal;
import mcbot.agent.memory.SegmentIndex;
import mcbot.agent.memory.SegmentRecall;
import mcbot.agent.memory.domain.ChatArchiveIndex.Segment;
import mcbot.agent.storage.ChatFiles;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SegmentRecallTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final UUID DEV = UUID.randomUUID();
    private static final UUID BOB = UUID.randomUUID();

    @Test
    public void oldCommitmentSurvivesManyPagesAndRenameButNotAnImpostorOrAnotherWorld() throws Exception {
        var world = temporary.newFolder().toPath();
        String oldId;
        try (var root = WorkspaceRoot.open(world)) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            add(store, journal, "old", "Dev", DEV, "我答应去冰原建造灯塔", "commitment", "灯塔");
            oldId = journal.lastId();
            for (int i = 0; i < 25; i++) {
                add(store, journal, "other" + i, "Dev", DEV, "仓库里还有" + i + "块石头", "fact", "仓库");
            }
            assertEquals(DEV, store.load().get(0).getPlayerUuid());
            assertNull(store.load().get(1).getPlayerUuid());
            assertFalse(store.chatFiles().index().contains("冰原"));
        }
        try (var root = WorkspaceRoot.open(world)) {
            var journal = new ChatJournal(root.transcript());
            assertNotNull(journal.restore());
            String recall = recall(journal, query("Renamed", DEV, "还记得去冰原建造灯塔的事吗？", 1024));
            assertFalse(recall.contains(DEV.toString()));
            assertFalse(recall.contains("仓库"));
            var item = JsonParser.parseString(recall).getAsJsonArray().get(0).getAsJsonObject();
            assertEquals("commitment", item.get("kind").getAsString());
            assertEquals("Dev", item.get("sender").getAsString());
            assertEquals("old", item.get("message_id").getAsString());
            assertEquals(oldId, item.get("archive_id").getAsString());
            assertEquals("我答应去冰原建造灯塔", item.get("quote").getAsString());
            assertTrue(item.get("assistant_silent").getAsBoolean());
            assertEquals("", recall(journal, query("Dev", BOB, "冰原灯塔", 1024)));
            assertEquals("", recall(journal, query("Bob", BOB, "冰原灯塔", 1024)));
            assertTrue(recall(journal, query("Bob", BOB, "Dev 的灯塔", 1024)).contains("冰原"));
            assertEquals("", recall(journal, query("Dev", DEV, "没有提过的彩虹矿脉", 1024)));
            assertEquals("", recall(journal, query("Dev", DEV, "你还记得我的彩虹矿脉吗？", 1024)));
            assertTrue(recall(journal, query("Renamed", DEV, "还记得我吗？", 1024)).contains("仓库"));
        }
        try (var other = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var journal = new ChatJournal(other.transcript());
            journal.restore();
            assertEquals("", recall(journal, query("Dev", DEV, "冰原灯塔", 1024)));
        }
    }

    @Test
    public void revisionsDoNotRequireTheUserToKnowTheNewCoordinates() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            add(store, journal, "1", "Dev", DEV, "主城在主世界 923 64 77", "location", "主城");
            add(store, journal, "2", "Bob", BOB, "主城在下界 -20 64 15", "location", "主城");
            add(store, journal, "3", "NewDev", DEV, "更正，主城改在主世界 80 63 -12", "correction", "主城");
            var where = query("NewDev", DEV, "主城在哪里？", 2048);
            String hits = recall(journal, where);
            assertTrue(hits.contains("correction"));
            assertTrue(hits.contains("下界"));
            assertFalse(hits.contains("923 64 77"));
            assertEquals("", recall(journal, query("NewDev", DEV, "923", 2048)));
            add(store, journal, "4", "NewDev", DEV, "取消主城选址", "retraction", "主城");
            assertNotNull(journal.restore());
            hits = recall(journal, where);
            assertTrue(hits.contains("retraction"));
            assertFalse(hits.contains("correction"));
            assertFalse(hits.contains("主世界"));
            assertTrue(hits.contains("下界"));
        }
    }

    @Test
    public void inPageRevisionsFollowTurnsEvenWhenTheModelListsAnOldClaimFirst() {
        var old = turn("old", "Dev", DEV, "营地在哪", "营地在南边");
        var update = turn("new", "Dev", DEV, "更正，营地在北边", "");
        var summary = new SegmentSummary("这里不应注入整页摘要", List.of(
                new Item("old", "assistant", "location", "营地", "营地在南边"),
                new Item("new", "player", "correction", "营地", "更正，营地在北边")));
        var request = query("Dev", DEV, "营地", 1024);
        var recall = new SegmentRecall(request.getCurrent());
        recall.accept(0, "page", List.of(old, update), summary);
        String result = RecallProjection.render(request, recall.result());
        assertTrue(result.contains("北边"));
        assertFalse(result.contains("南边"));
        assertFalse(result.contains("整页摘要"));
    }

    @Test
    public void capsDiskReadsEvidenceCountAndExactEncodedBudget() throws Exception {
        var query = query("Dev", DEV, "仓库", 10000);
        var hints = new ArrayList<Segment>();
        for (int i = 0; i < INDEXED_SEGMENTS; i++) {
            var turn = turn("" + i, "Dev", DEV, "仓库有青金石", "");
            hints.add(SegmentIndex.build("" + i, "digest", List.of(turn), summary(turn, "fact", "仓库")));
        }
        var offsets = new SegmentRecall(query.getCurrent()).candidates(hints.size(), hints);
        assertTrue(new Gson().toJson(hints).getBytes(StandardCharsets.UTF_8).length < ChatFiles.MAX_BYTES);
        assertEquals(CANDIDATE_PAGES, offsets.size());
        assertEquals(Integer.valueOf(INDEXED_SEGMENTS - 1), offsets.get(0));
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            for (int i = 0; i < 8; i++) {
                add(store, journal, "p" + i, "Dev", DEV, "仓库第" + i + "层有\"青金石\"", "fact", "仓库");
            }
            String result = recall(journal, query);
            var rows = JsonParser.parseString(result).getAsJsonArray();
            assertEquals(RECALL_ITEMS, rows.size());
            assertEquals("p7", rows.get(0).getAsJsonObject().get("message_id").getAsString());
            int budget = rows.get(0).toString().length() + 2;
            String one = recall(journal, query("Dev", DEV, "仓库", budget));
            assertTrue(one.length() <= budget);
            assertEquals(1, JsonParser.parseString(one).getAsJsonArray().size());
            assertEquals("", recall(journal, query("Dev", DEV, "仓库", 8)));
        }
    }

    @Test
    public void pendingPagesYieldToOtherWorkThenRetryWithoutMovingTheActiveTail() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            append(store, journal, turn("old", "Dev", DEV, "森林营地", ""), null);
            append(store, journal, turn("retry", "Dev", DEV, "森林营地改址", ""), null);
            append(store, journal, turn("huge", "Dev", DEV, "大".repeat(18000), ""), null);
            String huge = journal.lastId();
            append(store, journal, turn("damaged", "Dev", DEV, "坏页", ""), null);
            String damaged = journal.lastId();
            store.chatFiles().saveArchive(damaged, "[]");
            var scheduled = new AtomicReference<Supplier<Runnable>>();
            var clock = new AtomicLong();
            var calls = new ArrayList<String>();
            var session = new PublicChatSession(store, (priority, task) -> {
                assertFalse(priority);
                assertNull(scheduled.getAndSet(task));
            }, clock::get);
            var input = new PublicChatInput("<Dev> 森林", 32000, ConversationWindow::estimateTokens, page -> {
                assertTrue(page.getMaxTokens() >= ChatLimits.MIN_SUMMARY_TOKENS);
                assertEquals(1, page.getTurns().size());
                var first = page.getTurns().get(0);
                calls.add(first.getPlayer().getUuid());
                if (calls.size() == 1) throw new java.net.http.HttpTimeoutException("timeout");
                return summary(first, "fact", "森林营地");
            }, () -> false);
            input.setPlayerUuid(DEV);
            session.acceptSilence(session.begin(input)); // Corrupt and oversized pages never reach the model.
            session.acceptSilence(session.begin(input));
            assertNull(scheduled.get());
            session.acceptSilence(session.begin(input));
            var commit = scheduled.getAndSet(null).get();
            session.accept(session.begin(input), "继续聊天");
            assertNull(scheduled.get());
            commit.run();
            session.acceptSilence(session.begin(input));
            assertNull(scheduled.get());
            clock.set(TimeUnit.SECONDS.toNanos(ChatLimits.SUMMARY_RETRY_SECONDS));
            for (int i = 0; i < 2; i++) {
                session.acceptSilence(session.begin(input));
                long through = store.size();
                scheduled.getAndSet(null).get().run();
                assertEquals(through, store.size());
            }
            assertEquals(List.of("retry", "old", "retry"), calls);
            var restored = journal.restore();
            assertEquals(damaged, restored.getLatestArchive());
            assertEquals(7, restored.getTurns().size());
            assertEquals("继续聊天", restored.getTurns().get(3).getAssistant().getText());
            assertTrue(restored.getSummary().isBlank());
            assertNull(journal.pendingSummary(Set.of(damaged, huge)));
            var frame = session.begin(input);
            assertNull(scheduled.get());
            assertTrue(frame.getRecalledHistory().contains("森林营地改址"));
            assertFalse(frame.getRecalledHistory().contains("excerpt"));
        }
    }

    @Test
    public void recallChargesEscapedPlayerEnvelopeOnlyAfterSixCompleteTurns() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            var old = turn("old", "Dev", DEV, "仓库" + "\"\\<".repeat(40), "");
            append(store, journal, old, null);
            var current = query("Dev", DEV, "仓库", 1024).getCurrent();
            var visible = java.util.Collections.nCopies(6, turn("recent", "Dev", DEV, "你好", "你好呀"));
            var raw = recall(journal, query("Dev", DEV, "仓库", 4096));
            var before = ConversationWindow.measure(List.of(PublicChatProjection.current(current, "")), null, null);
            var after = ConversationWindow.measure(List.of(PublicChatProjection.current(current, "", raw)), null, null);
            var pair = ConversationWindow.measure(PublicChatProjection.history(visible.get(0)), null, null);
            int tokens = after.estimatedCost() - before.estimatedCost() + 6 * pair.estimatedCost();
            int chars = after.estimatedChars() - before.estimatedChars() + 6 * pair.estimatedChars();
            assertTrue(chars > raw.length() + 6 * pair.estimatedChars());
            for (int delta : List.of(-1, 0, 1)) {
                var request = new PublicChatInput("<Dev> 仓库", tokens - Math.max(0, delta),
                        ConversationWindow::estimateTokens, null, () -> false);
                request.setHistoryChars(chars + Math.min(0, delta));
                var budget = new ChatCompaction(request, ChatConfig.DEFAULTS);
                assertEquals(0, budget.firstVisible(visible, ""));
                assertEquals(delta == 0 ? raw : "", recall(journal, budget.recallBudget(current, "", visible, 0)));
            }
        }
    }

    @Test
    public void pendingAndLegacyPagesOnlySupplySafeBoundedQuotes() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            var journal = new ChatJournal(store);
            var old = turn("old", "Dev", null, "关于森林", "森林营地有帐篷");
            append(store, journal, old, null);
            String first = journal.lastId();
            append(store, journal, turn("bad", "Dev", DEV, "/tell Dev 森林", ""), null);
            String latest = journal.lastId();
            assertEquals(first, journal.pendingSummary(Set.of(latest)));
            assertNull(journal.pendingSummary(Set.of(first, latest)));
            String result = recall(journal, query("Dev", DEV, "森林营地", 1024));
            assertTrue(result.contains("森林营地有帐篷"));
            assertTrue(result.contains("excerpt"));
            assertFalse(result.contains("/tell"));
            assertFalse(result.contains("summary"));
            assertTrue(journal.completeSummary(first, new SegmentSummary("助手说森林营地有帐篷",
                    List.of(new Item("old", "assistant", "location", "森林营地", "森林营地有帐篷")))));
            var row = JsonParser.parseString(recall(journal, query("Dev", DEV, "森林营地", 1024)))
                    .getAsJsonArray().get(0).getAsJsonObject();
            assertEquals("assistant", row.get("source").getAsString());
            assertEquals("aold", row.get("message_id").getAsString());
            assertEquals("old", row.get("player_message_id").getAsString());
            store.chatFiles().saveArchive(first, "tampered");
            assertEquals("", recall(journal, query("Dev", DEV, "森林营地", 1024)));
        }
    }

    private static RecallParam query(String name, UUID uuid, String text, int max) {
        return new RecallParam(new PublicChatLine("current", "time", name, text, uuid), max, String::length);
    }

    private static PublicChatTurn turn(String id, String name, UUID uuid, String user, String assistant) {
        return new PublicChatTurn(new PublicChatLine(id, "time", name, user, uuid),
                new PublicChatLine("a" + id, "time", null, assistant), assistant.isEmpty());
    }

    private static SegmentSummary summary(PublicChatTurn turn, String kind, String topic) {
        var player = turn.getPlayer();
        var item = new Item(player.getUuid(), "player", kind, topic, player.getText());
        return new SegmentSummary(player.getSender() + "提到" + topic, List.of(item));
    }

    private static void add(TranscriptStore store, ChatJournal journal, String id, String name, UUID uuid,
                            String quote, String kind, String topic) throws IOException {
        var turn = turn(id, name, uuid, quote, "");
        append(store, journal, turn, summary(turn, kind, topic));
    }
}
