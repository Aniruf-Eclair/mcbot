package mcbot.agent.context;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.runtime.QueryLoop;
import mcbot.agent.runtime.QueryOptions;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ConversationWindowTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void reopenReplaysStructuredCallsAndErrorsWithoutLeakingPrivateProviderMetadata() throws Exception {
        Path world = temporary.newFolder().toPath();
        try (var workspace = WorkspaceRoot.open(world)) {
            var first = call("a");
            first.setArguments(Map.of("data", Arrays.asList(9007199254740993L, null, true)));
            first.setThoughtSignature("signature");
            AtomicInteger turns = new AtomicInteger();
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(workspace.transcript()).userText("读脚本")
                    .modelClient((system, messages) -> {
                        var turn = new ModelTurn();
                        if (turns.incrementAndGet() == 1) {
                            turn.setToolCalls(List.of(first, call("b")));
                            turn.setReasoningContent("private");
                        } else {
                            turn.setText("done");
                        }
                        return turn;
                    })
                    .toolExecutor((name, args) -> {
                        if (args.isEmpty()) throw new IllegalStateException("failed");
                        return "ok";
                    }).build());
        }
        try (var reopened = WorkspaceRoot.open(world)) {
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(reopened.transcript()).userText("继续")
                    .modelClient((system, messages) -> {
                        assertEquals(List.of("user", "assistant", "tool", "tool", "assistant", "user"),
                                messages.stream().map(ChatMessage::getRole).toList());
                        var first = messages.get(1).getToolCalls().get(0);
                        assertEquals("signature", first.getThoughtSignature());
                        assertNull(messages.get(1).getReasoningContent());
                        List<?> data = (List<?>) first.getArguments().get("data");
                        assertEquals("9007199254740993", data.get(0).toString());
                        assertNull(data.get(1));
                        assertEquals("a", messages.get(2).getToolCallId());
                        assertEquals("inspect", messages.get(2).getName());
                        assertFalse(messages.get(2).isToolError());
                        assertEquals("b", messages.get(3).getToolCallId());
                        assertTrue(messages.get(3).isToolError());
                        assertEquals("failed", messages.get(3).getContent());
                        return new ModelTurn();
                    }).toolExecutor((name, args) -> { throw new AssertionError("Replayed a side effect"); }).build());
        }
        assertFalse(Files.readString(world.resolve("context/transcript.jsonl")).contains("private"));
    }

    @Test
    public void dropsOnlyIncompleteOrOrphanedGroupsEvenAcrossDamagedLines() throws Exception {
        Path world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            var store = root.transcript();
            TranscriptHistory.append(store, receipt("orphan"));
            TranscriptHistory.append(store, player("hello"));
            TranscriptHistory.append(store, batch("a", "b"));
            TranscriptHistory.append(store, receipt("a"));
            TranscriptHistory.append(store, batch("complete"));
            TranscriptHistory.append(store, receipt("complete"));
            TranscriptHistory.append(store, batch("wrong-id"));
            TranscriptHistory.append(store, receipt("unknown"));
            TranscriptHistory.append(store, batch("torn"));
            Files.writeString(world.resolve("context/transcript.jsonl"), "{\"uuid\":", StandardOpenOption.APPEND);
            TranscriptHistory.append(store, receipt("torn"));
            TranscriptHistory.append(store, batch("last"));
            TranscriptHistory.append(store, receipt("last"));
            var messages = TranscriptHistory.loadConversationMessages(store);
            assertEquals(5, messages.size());
            assertEquals("complete", messages.get(2).getToolCallId());
            assertEquals("last", messages.get(4).getToolCallId());
        }
    }

    @Test
    public void seeksPastOversizedLineAndResumesWithLegacyText() throws Exception {
        Path world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            var store = root.transcript();
            store.append(new Message("m1", "user", List.of(new TextBlock("鱼".repeat(QueryLimits.MAX_TRANSCRIPT_READ_BYTES)))));
            assertTrue(TranscriptHistory.loadConversationMessages(store).isEmpty());
            String legacy = """
                    {"uuid":"u","role":"user","content":[{"type":"text","text":"旧记录"}],"recordedAt":"2025"}
                    """;
            Files.writeString(world.resolve("context/transcript.jsonl"), legacy, StandardOpenOption.APPEND);
            var messages = TranscriptHistory.loadConversationMessages(store);
            assertEquals(1, messages.size());
            assertEquals("旧记录", messages.get(0).getContent());
        }
    }

    @Test
    public void publicReplayRequiresAdjacentPairsAndLeavesOldRecordsIntact() throws Exception {
        Path world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            var store = root.transcript();
            var file = world.resolve("context/transcript.jsonl");
            TranscriptHistory.append(store, reply("开头孤立"), true);
            TranscriptHistory.append(store, player("<Alice> ？"), true);
            TranscriptHistory.append(store, player("<Bob> 你好"), true);
            TranscriptHistory.append(store, reply("<Alice>  ?"), true);
            TranscriptHistory.append(store, player("<Bob> 私有间隔"), true);
            TranscriptHistory.append(store, player("private"));
            TranscriptHistory.append(store, reply("孤立"), true);
            TranscriptHistory.append(store, player("<Alice> 工具间隔"), true);
            TranscriptHistory.append(store, batch("tool"), true);
            TranscriptHistory.append(store, reply("孤立"), true);
            TranscriptHistory.append(store, player("<Bob> 损坏间隔"), true);
            Files.writeString(file, "{\"uuid\":", StandardOpenOption.APPEND);
            TranscriptHistory.append(store, reply("孤立"), true);
            TranscriptHistory.append(store, player(" "), true);
            TranscriptHistory.append(store, reply("无效问题"), true);
            TranscriptHistory.append(store, player("<Alice> 空回答"), true);
            TranscriptHistory.append(store, reply("  "), true);
            TranscriptHistory.append(store, reply("孤立"), true);
            TranscriptHistory.append(store, player("<Alice> 好"), true);
            TranscriptHistory.append(store, reply("好"), true);
            TranscriptHistory.append(store, player("<Bob> 好"), true);
            TranscriptHistory.append(store, reply("<Alice> 好，你也好！"), true);
            TranscriptHistory.append(store, player("<Bob> 未完成"), true);

            String original = Files.readString(file);
            var messages = TranscriptHistory.loadConversationMessages(store, true);
            assertEquals(List.of("<Alice> 好", "好", "<Bob> 好", "<Alice> 好，你也好！"),
                    messages.stream().map(ChatMessage::getContent).toList());
            assertEquals(original, Files.readString(file));
        }
    }

    @Test
    public void publicReplayAndLiveBudgetsKeepWholePairsAndTheLatestPlayer() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            TranscriptHistory.append(store, player("<Alice> 旧"), true);
            TranscriptHistory.append(store, reply("鱼".repeat(QueryLimits.MAX_TRANSCRIPT_HISTORY_CHARS)), true);
            assertTrue(TranscriptHistory.loadConversationMessages(store, true).isEmpty());
            for (int i = 0; i < QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES / 2; i++) {
                TranscriptHistory.append(store, player("<Alice> " + i), true);
                TranscriptHistory.append(store, reply("回答" + i), true);
            }
            var raw = new ArrayList<>(TranscriptHistory.loadConversationMessages(store, true));
            raw.add(player("<Bob> 最新"));
            var trimmed = ConversationWindow.forQuery(raw, "", List.of(), 1_000_000);
            assertEquals(QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES - 1, trimmed.size());
            assertEquals("<Alice> 1", trimmed.get(0).getContent());
            assertEquals("<Bob> 最新", trimmed.get(trimmed.size() - 1).getContent());
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(store).userText("<Bob> 最新").publicChat(true)
                    .modelClient((system, messages) -> {
                        assertEquals(61, messages.size());
                        for (int i = 0; i < messages.size() - 1; i += 2) {
                            assertEquals("user", messages.get(i).getRole());
                            assertEquals("assistant", messages.get(i + 1).getRole());
                            var row = JsonParser.parseString(messages.get(i).getContent()).getAsJsonObject();
                            assertEquals("history_message", row.get("kind").getAsString());
                            assertEquals("Alice", row.get("sender").getAsString());
                            assertEquals(30 + i / 2, row.get("text").getAsInt());
                            assertEquals("<message>回答" + (30 + i / 2) + "</message>", messages.get(i + 1).getContent());
                        }
                        var latest = JsonParser.parseString(messages.get(messages.size() - 1).getContent()).getAsJsonObject();
                        assertEquals("Bob", latest.get("sender").getAsString());
                        assertEquals("最新", latest.get("text").getAsString());
                        assertFalse(latest.has("earlier_summary"));
                        assertFalse(latest.has("recalled_history"));
                        return new ModelTurn();
                    }).build());
        }
    }

    @Test
    public void calibratedLimitChargesTheSameUnitsAsTheObservedRequest() {
        String system = "系统说明";
        var older = player("older");
        var reply = reply("刚刚好");
        var latest = player("请继续");
        var messages = List.of(older, reply, latest);
        int full = ConversationWindow.estimateTokens(messages, system, null);
        assertEquals(full, ConversationWindow.estimateTokens(system) + ConversationWindow.estimateTokens(older)
                + ConversationWindow.estimateTokens(reply) + ConversationWindow.estimateTokens(latest));
        assertEquals(messages, ConversationWindow.forQuery(messages, system, null, full));
        assertEquals(List.of(latest), ConversationWindow.forQuery(messages, system, null, full - 1));
        assertThrows(AgentException.class,
                () -> ConversationWindow.forQuery(messages, system, null, ConversationWindow.estimateTokens(latest)));
    }

    @Test
    public void appliesCjkAndAsciiBudgetsAndPinsLatestPlayerText() {
        var recent = player("继续");
        var large = player("鱼".repeat(33_000));
        var tooManyChars = player("x".repeat(QueryLimits.MAX_TRANSCRIPT_HISTORY_CHARS + 1));
        assertEquals(List.of(large, recent), ConversationWindow.replay(List.of(large, recent)));
        assertEquals(List.of(large, recent), ConversationWindow.forQuery(List.of(large, recent), "", List.of(), 40_000));
        assertEquals(List.of(recent), ConversationWindow.forQuery(List.of(large, recent), "", List.of(), 32_000));
        assertEquals(List.of(recent), ConversationWindow.replay(List.of(tooManyChars, recent)));
        assertThrows(AgentException.class,
                () -> ConversationWindow.forQuery(List.of(tooManyChars), "", List.of(), 1_000_000));
        assertThrows(AgentException.class,
                () -> ConversationWindow.forQuery(List.of(recent), "词".repeat(33_000), null, 32_000));
        assertEquals(List.of(recent), ConversationWindow.replay(List.of(
                player("old"), batch("a"), receipt("a"), tooManyChars, recent)));
    }

    @Test
    public void repeatedLargeToolResultsStayBoundedAndAreEvictedAsBatches() throws Exception {
        String huge = "鱼".repeat(250_000);
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            AtomicInteger turns = new AtomicInteger();
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).userText("current")
                    .modelClient((system, messages) -> {
                        int turn = turns.incrementAndGet();
                        assertEquals("current", messages.get(0).getContent());
                        if (turn > 1) {
                            assertEquals(1 + 4 * Math.min(turn - 1, 5), messages.size());
                            assertTrue(ConversationWindow.measure(messages, system, null).estimatedChars()
                                    <= QueryLimits.MAX_TRANSCRIPT_HISTORY_CHARS);
                            for (int first = 1; first < messages.size(); first += 4) {
                                int total = 0;
                                for (int i = 0; i < 3; i++) {
                                    ChatMessage result = messages.get(first + i + 1);
                                    assertEquals(messages.get(first).getToolCalls().get(i).getId(), result.getToolCallId());
                                    assertTrue(result.getContent().endsWith("[tool output truncated]"));
                                    assertTrue(result.getContent().length() <= QueryLimits.MAX_TOOL_RESULT_CHARS);
                                    total += result.getContent().length();
                                }
                                assertTrue(total <= QueryLimits.MAX_TOOL_BATCH_CHARS);
                            }
                        }
                        var response = new ModelTurn();
                        if (turn < 7) response.setToolCalls(List.of(call("a" + turn), call("b" + turn), call("c" + turn)));
                        else response.setText("done");
                        return response;
                    }).toolExecutor((name, args) -> huge).build());
            assertEquals(7, turns.get());
            var history = TranscriptHistory.loadConversationMessages(root.transcript());
            assertEquals("current", history.get(0).getContent());
            assertEquals("done", history.get(history.size() - 1).getContent());
            assertEquals(22, history.size());
        }
    }

    private static ToolCall call(String id) {
        ToolCall call = new ToolCall();
        call.setId(id);
        call.setName("inspect");
        call.setArguments(Map.of());
        return call;
    }

    private static ChatMessage batch(String... ids) {
        var message = new ChatMessage();
        message.setRole("assistant");
        message.setToolCalls(Arrays.stream(ids).map(ConversationWindowTest::call).toList());
        return message;
    }

    private static ChatMessage receipt(String id) {
        var result = new ChatMessage();
        result.setRole("tool");
        result.setToolCallId(id);
        result.setName("inspect");
        result.setContent("result");
        return result;
    }

    private static ChatMessage player(String text) {
        var player = new ChatMessage();
        player.setRole("user");
        player.setContent(text);
        return player;
    }

    private static ChatMessage reply(String text) {
        var reply = new ChatMessage();
        reply.setRole("assistant");
        reply.setContent(text);
        return reply;
    }
}
