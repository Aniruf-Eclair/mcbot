package mcbot.agent.session;

import mcbot.agent.AgentTest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.agent.session.SegmentJournalTest.recall;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import mcbot.agent.context.ChatCompaction;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatActions;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.TranscriptHistory;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatAction;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.exception.AgentException;
import mcbot.agent.memory.ChatJournal;
import mcbot.agent.tool.MovementReceipts;
import mcbot.agent.tool.domain.MovementFacts;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PublicChatActionsTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final UUID PLAYER = UUID.randomUUID();
    private static final List<PublicChatAction> MIXED = List.of(
            new PublicChatAction(1, "perception", "SUCCESS", null),
            new PublicChatAction(2, "run_command", "FAILED", "COMMAND_FAILED"),
            new PublicChatAction(3, "run_command", "TIMEOUT", "TIMEOUT"),
            new PublicChatAction(4, "unknown", "FAILED", "UNAVAILABLE"),
            new PublicChatAction(5, "lua", "SUCCESS", null),
            new PublicChatAction(6, "lua", "FAILED", "FAILED"),
            new PublicChatAction(7, "lua", "INTERRUPTED", "INTERRUPTED"),
            new PublicChatAction(8, "lua", "UNKNOWN", "UNKNOWN"));

    @Test
    public void distinguishesMissingLegacyHistoryFromPlansSilenceAndPerActionOutcomesAcrossSaves() throws Exception {
        var world = temporary.newFolder().toPath();
        var transcript = world.resolve("context/transcript.jsonl");
        List<PublicChatTurn> original;
        try (var root = WorkspaceRoot.open(world)) {
            var store = root.transcript();
            legacyPair(store, "旧问题", "旧答复");
            assertFalse(Files.readString(transcript).contains("\"actions\""));
            var session = new PublicChatSession(store);
            session.accept(session.begin(input("{\"actions\":[{\"status\":\"SUCCESS\"}]}")), "我这就去做");
            session.acceptSilence(session.begin(input("闲聊")));
            var actions = new ArrayList<>(MIXED);
            session.accept(session.begin(input("看一看并尝试")), "只完成了一部分", actions);
            actions.clear();
            original = session.begin(input("后来呢")).getTurns();
            assertEquals(4, original.size());
            assertNull(original.get(0).getActions());
            assertFalse(history(original.get(0)).has("actions"));
            assertTrue(history(original.get(1)).getAsJsonArray("actions").isEmpty());
            assertTrue(history(original.get(2)).get("assistant_silent").getAsBoolean());
            assertTrue(history(original.get(2)).getAsJsonArray("actions").isEmpty());
            var mixed = original.get(3);
            assertEquals(MIXED, mixed.getActions());
            assertThrows(UnsupportedOperationException.class, () -> mixed.getActions().clear());
            assertEquals(MIXED, store.load().get(7).getActions());
            var rows = history(mixed).getAsJsonArray("actions");
            assertEquals(MIXED.size(), rows.size());
            assertEquals(Set.of("sequence", "tool", "status"), rows.get(0).getAsJsonObject().keySet());
            assertEquals("COMMAND_FAILED", rows.get(1).getAsJsonObject().get("issue").getAsString());
            assertFalse(rows.toString().contains(PLAYER.toString()));
            assertEquals("<message>只完成了一部分</message>", PublicChatProjection.history(mixed).get(1).getContent());
            for (var message : PublicChatProjection.history(mixed)) {
                assertNull(message.getToolCalls());
                assertNull(message.getToolCallId());
                assertNotEquals("tool", message.getRole());
            }
            assertFalse(PublicChatProjection.current(mixed.getPlayer(), "").getContent().contains("actions"));
            assertTrue(TranscriptHistory.loadConversationMessages(store).isEmpty());
        }
        try (var other = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            assertTrue(new PublicChatSession(other.transcript()).begin(input("后来呢")).getTurns().isEmpty());
        }
        try (var reopened = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(reopened.transcript());
            assertEquals(original, session.begin(input("恢复")).getTurns());
        }
    }

    @Test
    public void failedReplyPreservesOnlyRealOutcomesNeverTheUnansweredRequestOrANotice() throws Exception {
        var world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            session.acceptActions(session.begin(input("没有执行的失败轮")), List.of());
            var frame = session.begin(input("不要回放这条请求"));
            assertTrue(frame.getTurns().isEmpty());
            session.acceptActions(frame, MIXED);
            assertThrows(AgentException.class, () -> session.acceptActions(frame, MIXED));
            var entries = root.transcript().load();
            assertEquals(3, entries.size());
            assertEquals("<Dev> 不要回放这条请求", entries.get(1).getContent().get(0).getText());
            assertEquals(TranscriptStore.PUBLIC_ACTIONS, entries.get(2).getRole());
            assertTrue(entries.get(2).getContent().isEmpty());
            assertEquals(MIXED, entries.get(2).getActions());
            assertTrue(TranscriptHistory.loadConversationMessages(root.transcript(), true).isEmpty());
            root.transcript().chatFiles().saveCheckpoint("broken");
        }
        try (var root = WorkspaceRoot.open(world)) {
            var turns = new PublicChatSession(root.transcript()).begin(input("继续")).getTurns();
            assertEquals(1, turns.size());
            var turn = turns.get(0);
            assertTrue(turn.isActionsOnly());
            assertFalse(turn.isSilent());
            assertEquals(MIXED, turn.getActions());
            assertEquals(1, PublicChatProjection.history(turn).size());
            var row = history(turn);
            assertEquals("history_actions", row.get("kind").getAsString());
            assertFalse(row.has("text"));
            assertFalse(row.has("assistant_silent"));
            var summary = PublicChatProjection.summaryMessage(turns).getContent();
            assertFalse(summary.contains("请求"));
            assertFalse(summary.contains("assistant"));
            assertTrue(summary.contains("COMMAND_FAILED"));
            assertFalse(SegmentSummaries.valid(summary(turn), turns));
        }
    }

    @Test
    public void historyAndSummaryBudgetsChargeTheWholeEscapedActionList() throws Exception {
        var actions = new ArrayList<>(MIXED);
        actions.add(new PublicChatAction(9, "walk", "FAILED", "WALK_FAILED",
                new MovementFacts(false, "PARTIAL", "EXECUTION", true, 0.4, 2d, 0.3, "BLOCK_CLEARANCE", null, null)));
        actions.add(new PublicChatAction(10, "move_to", "FAILED", "WALK_FAILED",
                new MovementFacts(false, "PARTIAL", "GOAL", true, 5d, null, null, "UNSUPPORTED", null, 4.125)));
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var session = new PublicChatSession(root.transcript());
            session.accept(session.begin(input("这次呢")), "部分失败", actions);
            var turns = session.begin(input("继续")).getTurns();
            var cost = ConversationWindow.measure(PublicChatProjection.history(turns.get(0)), null, null);
            var request = new PublicChatInput("<Dev> 看看", cost.estimatedCost(), String::length, null, () -> false);
            request.setHistoryChars(cost.estimatedChars() - 1);
            assertTrue(session.begin(request).getTurns().isEmpty());
            request.setHistoryChars(cost.estimatedChars());
            assertEquals(turns, session.begin(request).getTurns());
            int tokens = ConversationWindow.estimateTokens(PublicChatProjection.summaryMessage(turns));
            request.setCompactionTokens(tokens - 1);
            var budget = new ChatCompaction(request, ChatConfig.DEFAULTS);
            assertNull(budget.page(turns, 1));
            request.setCompactionTokens(tokens);
            assertEquals(turns, budget.page(turns, 1).getTurns());
        }
    }

    @Test
    public void rawCheckpointArchiveSummaryAndRecallPreserveOldAndNewMovementRecords() throws Exception {
        var world = temporary.newFolder().toPath();
        var old = List.of(new PublicChatAction(1, "walk_to", "SUCCESS", null),
                new PublicChatAction(2, "walk_relative", "FAILED", "WALK_FAILED"),
                new PublicChatAction(3, "move_to", "FAILED", "REPEATED"));
        var receipt = MovementReceipts.read(mcbot.mcp.catalog.enums.ToolCapability.WALK, """
                {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":true,
                 "actual_displacement":0.4,"requested_distance":2,"forward_progress":0.3,
                 "stop_reason":"BLOCK_CLEARANCE","horizontal_contact":true,
                 "origin":{"x":12345.5,"y":64,"z":0},"final_feet":{"x":12345.9,"y":64,"z":0},
                 "reference_id":"private-player-reference"}
                """);
        var partial = MovementReceipts.read(mcbot.mcp.catalog.enums.ToolCapability.MOVE_TO, """
                {"success":false,"outcome":"PARTIAL","stage":"GOAL","started":true,
                 "actual_displacement":5,"stop_reason":"UNSUPPORTED","remaining_distance":4.125,
                 "origin":{"x":12345.5,"y":64,"z":0},"final_feet":{"x":12350.5,"y":64,"z":0},
                 "original_target":{"x":12350.5,"y":68.125,"z":0}}
                """);
        var movement = List.of(new PublicChatAction(1, "walk", "FAILED", "WALK_FAILED", receipt.getFacts()),
                new PublicChatAction(2, "move_to", "FAILED", "WALK_FAILED", partial.getFacts()));
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            session.accept(session.begin(input("旧的灯塔任务")), "到了一个地点", old);
            session.acceptActions(session.begin(input("新的灯塔任务")), movement);
            var saved = new PublicChatSession(root.transcript()).begin(input("恢复")).getTurns();
            assertEquals(List.of(old, movement), saved.stream().map(PublicChatTurn::getActions).toList());
            String summary = PublicChatProjection.summaryMessage(saved).getContent();
            assertTrue(summary.contains("walk_to") && summary.contains("\"forward_progress\":0.3"));
            assertTrue(summary.contains("REPEATED"));
            assertTrue(summary.contains("\"horizontal_contact\":true"));
            assertTrue(summary.contains("\"remaining_distance\":4.125"));
            assertEquals(movement, root.transcript().load().get(3).getActions());
            String raw = Files.readString(world.resolve("context/transcript.jsonl"));
            assertTrue(raw.contains("\"horizontal_contact\":true"));
            assertTrue(raw.contains("\"remaining_distance\":4.125"));
            assertFalse(raw.contains("original_target") || raw.contains("12350"));
            assertFalse(raw.contains("12345") || raw.contains("origin") || raw.contains("final_feet")
                    || raw.contains("private-player-reference"));
            for (int i = 3; i < 61; i++) legacyPair(root.transcript(), "闲谈" + i, "嗯");
            var frame = session.begin(input("灯塔任务结果呢"));
            String recall = frame.getRecalledHistory();
            assertTrue(recall.contains("walk_to") && recall.contains("BLOCK_CLEARANCE"));
            assertTrue(recall.contains("horizontal_contact"));
            assertFalse(recall.contains("新的灯塔任务") || recall.contains("12345"));
            root.transcript().chatFiles().saveCheckpoint("damaged");
        }
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            var archive = session.archives(0, 1).get(0).getId();
            var page = session.readArchive(archive);
            assertEquals(List.of(old, movement), page.subList(0, 2).stream().map(PublicChatTurn::getActions).toList());
            String recall = session.begin(input("灯塔任务结果呢")).getRecalledHistory();
            assertTrue(recall.contains("BLOCK_CLEARANCE") && recall.contains("horizontal_contact"));
            assertTrue(recall.contains("remaining_distance") && recall.contains("4.125"));
            assertFalse(recall.contains("original_target") || recall.contains("12350"));
            assertFalse(recall.contains("12345") || recall.contains("private-player-reference"));
        }
    }

    @Test
    public void archiveAndVerifiedQuotesUseOriginalActionsEvenAfterSummaryRepairAndReopen() throws Exception {
        var world = temporary.newFolder().toPath();
        String id;
        try (var root = WorkspaceRoot.open(world)) {
            var store = root.transcript();
            var session = new PublicChatSession(store);
            session.accept(session.begin(input("灯塔项目")), "我去处理", MIXED);
            session.acceptActions(session.begin(input("沙漠任务请执行")), MIXED);
            session.accept(session.begin(input("搭桥计划")), "我去想办法");
            for (int i = 3; i < 60; i++) legacyPair(store, "闲谈" + i, "嗯");
            var frame = session.begin(input("灯塔项目"));
            assertTrue(frame.getRecalledHistory().contains("COMMAND_FAILED"));
            assertTrue(frame.getRecalledHistory().contains("excerpt"));
            id = session.archives(0, 1).get(0).getId();
            var page = session.readArchive(id);
            assertEquals(MIXED, page.get(0).getActions());
            assertTrue(page.get(1).isActionsOnly());
            assertEquals("沙漠任务请执行", page.get(1).getPlayer().getText());
            var data = JsonParser.parseString(PublicChatProjection.summaryMessage(page).getContent()).getAsJsonObject();
            var rows = data.getAsJsonArray("turns");
            assertEquals(history(page.get(0)).get("actions"), rows.get(0).getAsJsonObject().get("actions"));
            assertFalse(data.toString().contains("沙漠任务请执行"));
            assertTrue(rows.get(2).getAsJsonObject().getAsJsonArray("actions").isEmpty());
            var journal = new ChatJournal(store);
            journal.restore();
            assertFalse(journal.completeSummary(id, summary(page.get(1))));
            assertTrue(journal.completeSummary(id, summary(page.get(0))));
            store.chatFiles().saveCheckpoint("damaged");
        }
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            var page = session.readArchive(id);
            var frame = session.begin(input("灯塔"));
            var recall = JsonParser.parseString(frame.getRecalledHistory()).getAsJsonArray();
            assertEquals(1, recall.size());
            var row = recall.get(0).getAsJsonObject();
            assertEquals("灯塔项目", row.get("quote").getAsString());
            assertEquals(history(page.get(0)).get("actions"), row.get("actions"));
            var journal = new ChatJournal(root.transcript());
            journal.restore();
            assertTrue(recall(journal, new RecallParam(frame.getCurrent(), 250, String::length)).isEmpty());
            var actions = session.begin(input("沙漠任务怎样了")).getRecalledHistory();
            assertTrue(actions.contains("history_actions"));
            assertTrue(actions.contains("INTERRUPTED"));
            assertFalse(actions.contains("沙漠任务请执行"));
            assertFalse(actions.contains("quote"));
            var impostor = input("沙漠任务怎样了");
            impostor.setPlayerUuid(UUID.randomUUID());
            assertTrue(session.begin(impostor).getRecalledHistory().isEmpty());
        }
    }

    @Test
    public void malformedRawActionBatchBreaksThePairInsteadOfReplayingTheSuccessAlone() throws Exception {
        var world = temporary.newFolder().toPath();
        var path = world.resolve("context/transcript.jsonl");
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            session.accept(session.begin(input("有损记录")), "不可重放", MIXED);
            session.accept(session.begin(input("下一轮")), "有效");
            root.transcript().chatFiles().saveCheckpoint("broken");
        }
        var original = Files.readString(path);
        for (String damaged : List.of(
                original.replace("COMMAND_FAILED", "untrusted output"),
                original.replace("perception", "custom_name"),
                original.replace("\"sequence\":2", "\"sequence\":1"),
                original.replace("\"status\":\"TIMEOUT\"", "\"status\":\"SUCCESS\""))) {
            Files.writeString(path, damaged);
            try (var root = WorkspaceRoot.open(world)) {
                assertThrows(IOException.class, root.transcript()::load);
                var turns = new PublicChatSession(root.transcript()).begin(input("继续")).getTurns();
                assertEquals(1, turns.size());
                assertEquals("下一轮", turns.get(0).getPlayer().getText());
                assertTrue(turns.get(0).getActions().isEmpty());
            }
        }
    }

    @Test
    public void limitsFieldsAndRejectsMalformedOrInconsistentOutcomesAsAUnit() throws Exception {
        for (var bad : List.of(
                new PublicChatAction(2, "lua", "SUCCESS", null),
                new PublicChatAction(1, "lua", "SUCCESS", "FAILED"),
                new PublicChatAction(1, "lua", "TIMEOUT", "INTERRUPTED"),
                new PublicChatAction(1, "run_command", "FAILED", "custom output"),
                new PublicChatAction(1, "run_command", "custom result", null))) {
            assertThrows(AgentException.class, () -> PublicChatActions.snapshot(List.of(bad)));
        }
        assertThrows(AgentException.class, () -> PublicChatActions.snapshot(
                Collections.nCopies(ChatLimits.MAX_ACTIONS + 1, MIXED.get(0))));
        var world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            var session = new PublicChatSession(root.transcript());
            var custom = new PublicChatAction(1, "token_/tp_" + PLAYER, "FAILED", "FAILED");
            session.accept(session.begin(input("请求")), "无效", List.of(custom));
            var raw = Files.readString(world.resolve("context/transcript.jsonl"));
            var files = root.transcript().chatFiles();
            assertFalse(raw.contains("token_"));
            assertFalse(files.checkpoint().contains("token_"));
            var checkpoint = JsonParser.parseString(files.checkpoint()).getAsJsonObject();
            var payload = checkpoint.getAsJsonObject("payload");
            var first = payload.getAsJsonArray("turns").get(0).getAsJsonObject();
            var action = first.getAsJsonArray("actions").get(0).getAsJsonObject();
            action.addProperty("status", "SUCCESS");
            action.remove("issue");
            action.addProperty("arguments", "/tp");
            checkpoint.addProperty("sha256", ChatJournal.digest(payload.toString().getBytes(UTF_8)));
            files.saveCheckpoint(checkpoint.toString());
            var restored = new PublicChatSession(root.transcript()).begin(input("结果")).getTurns().get(0);
            assertEquals(List.of(new PublicChatAction(1, "unknown", "FAILED", "FAILED")), restored.getActions());
            assertFalse(history(restored).toString().contains("/tp"));
        }
    }

    private static PublicChatInput input(String text) {
        var input = new PublicChatInput("<Dev> " + text, 32000, ConversationWindow::estimateTokens, null, () -> false);
        input.setPlayerUuid(PLAYER);
        return input;
    }

    private static JsonObject history(PublicChatTurn turn) {
        return JsonParser.parseString(PublicChatProjection.history(turn).get(0).getContent()).getAsJsonObject();
    }

    private static SegmentSummary summary(PublicChatTurn turn) {
        var player = turn.getPlayer();
        return new SegmentSummary("玩家提到项目", List.of(new SegmentSummary.Item(
                player.getUuid(), "player", "open", null, player.getText())));
    }

    private static void legacyPair(TranscriptStore store, String player, String assistant) throws IOException {
        store.appendPublic(new Message(UUID.randomUUID().toString(), "user", List.of(new TextBlock("<Dev> " + player))));
        store.appendPublic(new Message(UUID.randomUUID().toString(), "assistant", List.of(new TextBlock(assistant))));
    }
}
