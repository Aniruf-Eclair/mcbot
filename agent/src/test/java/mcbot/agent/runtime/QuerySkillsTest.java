package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class QuerySkillsTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final ToolDefinition INSPECT = new ToolDefinition("inspect", "inspect summary",
            Group.SENSE, ToolCapability.NONE, Map.of(), "FULL_EXTERNAL_HELP", "MODEL_HELP");
    private static final ToolDefinition MOVE = new ToolDefinition("move_to", "move summary",
            Group.ACTION, ToolCapability.MOVE_TO, Map.of(), "MOVE_HELP", " ");

    private static QueryOptions.QueryOptionsBuilder query(WorkspaceRoot root) {
        return QueryOptions.builder().publicChat(true).catalog(AgentCatalogDocuments.empty())
                .userText("<A> 看一下").transcript(root.transcript()).modelTools(List.of(INSPECT, MOVE))
                .toolExecutor((name, args) -> { throw new AssertionError("Unexpected business call " + name); });
    }

    private static ToolCall call(String id, String tool, Map<String, Object> args) {
        var call = new ToolCall();
        call.setId(id);
        call.setName(tool);
        call.setArguments(args);
        return call;
    }

    private static ToolCall read(String name) {
        return call("read-" + name, "activate_skill", Map.of("name", name));
    }

    private static ModelTurn turn(String text, ToolCall... calls) {
        var result = new ModelTurn();
        result.setText(text);
        result.setToolCalls(List.of(calls));
        return result;
    }

    private static void once(String system, String text) {
        assertTrue(system.contains(text));
        assertEquals(system.indexOf(text), system.lastIndexOf(text));
    }

    @Test public void mixedBatchPreservesFailuresAndOnlyRealToolsProduceActions() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var dispatched = new AtomicInteger();
            var result = QueryLoop.run(query(root).toolExecutor((name, args) -> {
                assertEquals("inspect", name);
                dispatched.incrementAndGet();
                return "{\"success\":false}";
            }).modelClient((system, messages) -> {
                assertFalse(system.contains("FULL_EXTERNAL_HELP"));
                if (messages.size() == 1) {
                    assertFalse(system.contains("MODEL_HELP") || system.contains("MOVE_HELP"));
                    return turn("", read("move_to"), call("a", "inspect", Map.of()), call("b", "inspect", Map.of()));
                }
                once(system, "MODEL_HELP");
                once(system, "MOVE_HELP");
                assertFalse(system.contains("activate_skill success"));
                assertEquals(2, system.lines().filter(line -> line.endsWith(" inspect failed")).count());
                assertFalse(messages.get(2).isToolError());
                assertTrue(messages.get(3).isToolError());
                assertTrue(messages.get(4).isToolError());
                return turn("<message>没能获取观察结果。</message>");
            }).build());
            assertEquals(2, dispatched.get());
            assertEquals(2, result.getPublicActions().size());
            assertEquals(2, root.transcript().load().get(1).getActions().size());
        }
    }

    @Test public void readingAndContinuingCannotCreateEvidenceOrSpendAnotherReadRound() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var count = new AtomicInteger();
            var result = QueryLoop.run(query(root).modelClient((system, messages) -> {
                assertFalse(system.contains("\naction_results"));
                int turn = count.incrementAndGet();
                if (turn == 1) return turn("", read("inspect"));
                once(system, "MODEL_HELP");
                if (turn == 2) return turn("<continue/>");
                return turn("", read("move_to"));
            }).build());
            assertTrue(result.getPublicActions().isEmpty());
            assertEquals(3, count.get());
            assertEquals(1, root.transcript().load().size());
        }
    }

    @Test public void compactionAndReopenRehydrateCurrentAuthorizedBodiesUntilReset() throws Exception {
        var world = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(world)) {
            var result = QueryLoop.run(query(root).modelClient((system, messages) -> {
                if (messages.size() == 1) return turn("", read("inspect"), read("move_to"));
                once(system, "MODEL_HELP");
                once(system, "MOVE_HELP");
                return turn("<message>明白了。</message>");
            }).build());
            assertTrue(result.getPublicActions().isEmpty());
            assertFalse(Files.readString(world.resolve("context/transcript.jsonl")).contains("MODEL_HELP"));
            for (int i = 0; i < ChatLimits.MAX_TURNS; i++) {
                root.transcript().appendPublic(new Message("u-" + i, "user", List.of(new TextBlock("<A> 问题" + i))));
                root.transcript().appendPublic(new Message("a-" + i, "assistant", List.of(new TextBlock("回答" + i))));
            }
            var session = new PublicChatSession(root.transcript());
            QueryLoop.run(query(root).publicSession(session).userText("<A> ?").modelClient((system, messages) -> {
                once(system, "MODEL_HELP");
                assertFalse(system.contains("MOVE_HELP"));
                assertTrue(messages.stream().noneMatch(row -> row.getContent().contains("MOVE_HELP")));
                return turn("<message>在的。</message>");
            }).build());
            assertFalse(session.archives(0, 2).isEmpty());
        }
        try (var root = WorkspaceRoot.open(world)) {
            var updated = new ToolDefinition("inspect", "summary", Group.SENSE, ToolCapability.NONE, Map.of(),
                    "UPDATED_DOCUMENT", null);
            QueryLoop.run(query(root).modelTools(List.of(updated, MOVE)).modelClient((system, messages) -> {
                once(system, "UPDATED_DOCUMENT");
                once(system, "MOVE_HELP");
                assertFalse(system.contains("MODEL_HELP"));
                return turn("<message>收到了。</message>");
            }).build());
            QueryLoop.run(query(root).publicChat(false).modelClient((system, messages) -> {
                assertFalse(system.contains("MODEL_HELP") || system.contains("MOVE_HELP"));
                return turn("private");
            }).build());
            root.archiveContext();
            QueryLoop.run(query(root).modelClient((system, messages) -> {
                assertEquals(1, messages.size());
                assertFalse(system.contains("MODEL_HELP") || system.contains("MOVE_HELP"));
                assertTrue(system.contains("activate_skill"));
                return turn("<message>新会话。</message>");
            }).build());
        }
    }

    @Test public void unavailableAndOversizedInstructionsNeverDisplaceAReceiptOrCountAsDelivered() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var large = new ToolDefinition("inspect", "summary", Group.SENSE, ToolCapability.NONE, Map.of(),
                    "TOO_BIG" + "长".repeat(8000), null);
            var result = QueryLoop.run(query(root).userText("<A> ?").modelTools(List.of(large, MOVE)).maxTurns(2)
                    .modelClient(new QueryModelClient() {
                        public int inputBudget() { return 6500; }
                        public ModelTurn complete(String system, List<ChatMessage> messages) {
                            throw new AssertionError("Missing model catalog");
                        }
                        public ModelTurn complete(String system, List<ChatMessage> messages, List<ToolDefinition> tools) {
                            assertTrue(ConversationWindow.estimateTokens(messages, system, tools) <= inputBudget());
                            assertFalse(system.contains("MOVE_HELP") || system.contains("TOO_BIG"));
                            assertEquals("user", messages.get(0).getRole());
                            if (messages.size() == 1) {
                                assertFalse(tools.toString().contains("move_to"));
                                return turn("", read("move_to"), read("inspect"));
                            }
                            assertTrue(tools.isEmpty());
                            assertEquals(4, messages.size());
                            assertTrue(messages.get(2).isToolError() && messages.get(3).isToolError());
                            return turn("<message>这次读不到。</message>");
                        }
                    }).build());
            assertEquals(2, result.getModelTurns());
            assertTrue(result.getPublicActions().isEmpty());
            QueryLoop.run(query(root).modelClient((system, messages) -> {
                assertFalse(system.contains("MODEL_HELP") || system.contains("MOVE_HELP"));
                return turn("<message>行。</message>");
            }).build());
        }
    }

    @Test public void rejectedRequestDoesNotCommitAnActivation() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            assertThrows(IOException.class, () -> QueryLoop.run(query(root).modelClient((system, messages) -> {
                if (messages.size() == 1) return turn("", read("inspect"));
                once(system, "MODEL_HELP");
                throw new IOException("Provider unavailable");
            }).build()));
            QueryLoop.run(query(root).modelClient((system, messages) -> {
                assertFalse(system.contains("MODEL_HELP"));
                return turn("<message>继续。</message>");
            }).build());
        }
    }
}
