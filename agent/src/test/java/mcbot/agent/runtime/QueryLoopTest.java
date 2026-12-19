package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import java.net.http.HttpTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.context.enums.PublicChatBinding;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.domain.QueryLoopResult;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.PublicChatLua;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class QueryLoopTest extends AgentTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void publicPromptAndToolSchemaAreCheckedBeforeWritingOrRetiringHistory() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var transcript = root.transcript();
            for (int i = 0; i < 15; i++) {
                for (String role : List.of("user", "assistant")) {
                    transcript.appendPublic(new Message(role + i, role, List.of(new TextBlock("line-" + i))));
                }
            }
            var session = new PublicChatSession(transcript);
            var options = QueryOptions.builder().transcript(transcript).publicChat(true).publicSession(session)
                    .userText("<Dev> " + "词".repeat(1_000))
                    .modelClient(new QueryModelClient() {
                        @Override public int inputBudget() { return 30_000; }
                        @Override public ModelTurn complete(String system, List<ChatMessage> messages) {
                            throw new AssertionError("No request expected");
                        }
                    }).build();
            var tool = new ToolDefinition("read", "", null, null, Map.of("doc", "词".repeat(15_000)), null, null);
            var query = new PublicChatQuery(options, () -> false);
            long before = transcript.size();
            assertThrows(AgentException.class, () -> query.begin("词".repeat(16_000), List.of(tool),
                    new QuerySkills(List.of(tool), options)));
            assertEquals(before, transcript.size());
            assertTrue(session.archives(0, 3).isEmpty());
        }
    }

    @Test
    public void queryUsesTheModelBudgetForPromptsAboveTheFormerTokenCeiling() throws Exception {
        String input = "词".repeat(40_000);
        var budget = new AtomicInteger(1_000_000);
        var model = new QueryModelClient() {
            @Override public int contextWindowTokens() { return 1_000_000; }
            @Override public int inputBudget() { return budget.get(); }
            @Override public ModelTurn complete(String system, List<ChatMessage> messages) {
                assertTrue(messages.get(messages.size() - 1).getContent().contains(input));
                var answer = new ModelTurn();
                answer.setText("<message>已收到。</message>");
                return answer;
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            for (boolean publicChat : List.of(false, true)) {
                var query = QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                        .transcript(root.transcript()).userText(publicChat ? "<Dev> " + input : input)
                        .toolExecutor((name, args) -> { throw new AssertionError("No tool expected"); })
                        .modelClient(model).publicChat(publicChat).build();
                budget.set(1_000_000);
                assertEquals(QueryTerminalReason.COMPLETED, QueryLoop.run(query).getReason());
                budget.set(32_000);
                assertThrows(AgentException.class, () -> QueryLoop.run(query));
            }
        }
    }

    @Test
    public void multi_turn_tool_loop_with_fake_model() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        QueryModelClient model = (system, conversation) -> {
            int n = calls.incrementAndGet();
            if (n == 1) {
                ModelTurn turn = new ModelTurn();
                turn.setText("");
                ToolCall call = new ToolCall();
                call.setId("call_1");
                call.setName("echo");
                call.setArguments(Map.of("value", "pick"));
                turn.setToolCalls(List.of(call));
                return turn;
            }
            ModelTurn turn = new ModelTurn();
            turn.setText("done:" + conversation.size());
            return turn;
        };
        AtomicInteger tools = new AtomicInteger();
        QueryToolExecutor executor = (name, args) -> {
            tools.incrementAndGet();
            assertEquals("echo", name);
            return "tool-ok";
        };
        try (WorkspaceRoot workspace = openWorkspace()) {
            QueryLoopResult result = QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .modelClient(model)
                    .toolExecutor(executor)
                    .transcript(workspace.transcript())
                    .userText("go")
                    .maxTurns(4)
                    .build());
            assertEquals(QueryTerminalReason.COMPLETED, result.getReason());
            assertEquals("done:3", result.getAssistantText());
            assertEquals(2, calls.get());
            assertEquals(1, tools.get());
            assertTrue(Files.readAllLines(transcriptFile()).size() >= 4);
        }
    }

    @Test
    public void insufficientImageBudgetPreservesTheFullReceiptAndNeverRepeatsTheTool() throws Exception {
        var calls = new AtomicInteger();
        var captures = new AtomicInteger();
        var png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(512, 288,
                java.awt.image.BufferedImage.TYPE_INT_RGB), "png", png);
        QueryToolExecutor executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> arguments) {
                calls.incrementAndGet();
                return "full observation";
            }

            @Override public ToolImage takeImage(String receipt) {
                captures.incrementAndGet();
                return new ToolImage(new ModelImage(png.toByteArray(), "legend"), "short");
            }
        };
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return true; }
            @Override public int inputBudget() {
                String prompt = MinecraftPrompts.minecraftSystemPrompt(AgentCatalogDocuments.empty(), null);
                return ConversationWindow.estimateTokens(prompt) + 240;
            }
            @Override public ModelTurn complete(String system, List<ChatMessage> conversation,
                    List<ToolDefinition> tools, ModelImage image) { throw new AssertionError("Over budget"); }
            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                var answer = new ModelTurn();
                if (calls.get() == 0) {
                    var call = new ToolCall();
                    call.setId("image_1");
                    call.setName("view");
                    answer.setToolCalls(List.of(call));
                } else {
                    assertEquals("full observation", conversation.get(conversation.size() - 1).getContent());
                    answer.setText("done");
                }
                return answer;
            }
        };
        try (var workspace = openWorkspace()) {
            var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(workspace.transcript()).userText("look").modelClient(model).toolExecutor(executor).build());
            assertEquals(QueryTerminalReason.COMPLETED, result.getReason());
            assertEquals(1, calls.get());
            assertEquals(1, captures.get());
            assertFalse(Files.readString(transcriptFile()).contains("legend"));
            assertTrue(Files.readString(transcriptFile()).contains("full observation"));
        }
    }

    @Test
    public void abort_stops_before_finishing() throws Exception {
        AtomicBoolean aborted = new AtomicBoolean();
        AtomicInteger calls = new AtomicInteger();
        QueryModelClient model = (system, conversation) -> {
            if (calls.incrementAndGet() >= 2) {
                aborted.set(true);
            }
            ModelTurn turn = new ModelTurn();
            ToolCall call = new ToolCall();
            call.setId("c");
            call.setName("loop");
            call.setArguments(Map.of());
            turn.setToolCalls(List.of(call));
            return turn;
        };
        try (WorkspaceRoot workspace = openWorkspace()) {
            QueryLoopResult result = QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .modelClient(model)
                    .toolExecutor((name, args) -> "x")
                    .transcript(workspace.transcript())
                    .userText("run")
                    .aborted(aborted::get)
                    .maxTurns(8)
                    .build());
            assertEquals(QueryTerminalReason.ABORTED, result.getReason());
            assertTrue(calls.get() >= 1);
        }
    }

    @Test
    public void publicChatDiscardsResponseThatArrivesAfterStop() throws Exception {
        var closed = new AtomicBoolean();
        try (var workspace = openWorkspace()) {
            var result = QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .modelClient((system, conversation) -> {
                        closed.set(true);
                        var turn = new ModelTurn();
                        turn.setText("stale");
                        return turn;
                    })
                    .transcript(workspace.transcript())
                    .userText("<Alice> test")
                    .publicChat(true)
                    .aborted(closed::get)
                    .build());
            assertEquals(QueryTerminalReason.ABORTED, result.getReason());
            assertEquals(1, result.getModelTurns());
            assertEquals(1, workspace.transcript().load().size());
            assertEquals("user", workspace.transcript().load().get(0).getRole());
        }
    }

    @Test
    public void publicDiagnosticsReportOnlyTheRequestCountsAndFixedCategories() throws Exception {
        try (var workspace = openWorkspace()) {
            for (String content : List.of("", "analysis: PRIVATE", "<private/>", "PRIVATE", "<message>PRIVATE</message>")) {
                var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                        .transcript(workspace.transcript()).userText("<Alice> PRIVATE").publicChat(true)
                        .modelClient((system, messages) -> {
                            var turn = new ModelTurn();
                            turn.setText(content);
                            turn.setReasoningContent("PRIVATE_THOUGHT");
                            return turn;
                        }).build());
                String expected = switch (content) {
                    case "" -> "INVALID format=EMPTY";
                    case "analysis: PRIVATE" -> "INVALID format=BLOCKED";
                    case "<private/>" -> "INVALID format=MALFORMED parse_issue=UNKNOWN_TAG";
                    case "PRIVATE" -> "MESSAGE format=PLAIN";
                    default -> "MESSAGE format=TAGGED";
                };
                assertEquals("public_chat request_id=test-id replay_turns=3 model_turns=1 outcome=" + expected,
                        PublicChatQuery.diagnostic("test-id", 3, result, false));
                assertEquals(expected.startsWith("MESSAGE") ? "PRIVATE" : null, result.getAssistantText());
            }
        }
    }

    @Test
    public void malformedMemoryAndNoticeGetOneSpeechCorrectionWithOriginalEvidence() throws Exception {
        var inspect = new ToolDefinition("perception", "Inspect", Group.SENSE, ToolCapability.PERCEPTION,
                Map.of(), null, null);
        for (String invalid : List.of("<memory><item>PRIVATE_ITEM</item></memory>",
                "[Notice] 工具调用已中止。", "<message>[Notice] 工具调用已中止。</message>")) {
            var turns = new AtomicInteger();
            var executions = new AtomicInteger();
            var call = new ToolCall();
            call.setId("sense");
            call.setName("perception");
            try (var workspace = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                        .transcript(workspace.transcript()).userText("<Alice> 周围有什么？").publicChat(true)
                        .modelTools(List.of(inspect)).toolExecutor((name, arguments) -> {
                            executions.incrementAndGet();
                            return "{\"truncated\":false,\"visible_entities\":[]}";
                        }).modelClient(new QueryModelClient() {
                            @Override public ModelTurn complete(String system, List<ChatMessage> messages) {
                                throw new AssertionError("Tools must be explicitly projected");
                            }

                            @Override public ModelTurn complete(String system, List<ChatMessage> messages,
                                    List<ToolDefinition> tools) {
                                var turn = new ModelTurn();
                                switch (turns.incrementAndGet()) {
                                    case 1 -> turn.setToolCalls(List.of(call));
                                    case 2 -> {
                                        turn.setText(invalid);
                                        turn.setReasoningContent("PRIVATE_THOUGHT");
                                    }
                                    case 3 -> {
                                        assertTrue(tools.isEmpty());
                                        assertTrue(system.contains("刚才的格式被拦截"));
                                        assertTrue(system.contains("本次未附图"));
                                        assertTrue(messages.get(0).getContent().contains("周围有什么？"));
                                        assertEquals("{\"truncated\":false,\"visible_entities\":[]}", messages.get(2).getContent());
                                        assertFalse(messages.toString().contains(invalid));
                                        assertFalse(messages.toString().contains("PRIVATE_THOUGHT"));
                                        turn.setText("<message>回执里没有可见实体。</message>");
                                    }
                                    default -> throw new AssertionError("Second correction");
                                }
                                return turn;
                            }
                        }).build());
                assertEquals("回执里没有可见实体。", result.getAssistantText());
                assertEquals(3, result.getModelTurns());
                assertEquals(1, executions.get());
                assertEquals(1, result.getPublicActions().size());
            }
            var trace = new ArrayList<String>();
            var rejected = new ModelTurn();
            rejected.setText(invalid);
            new PublicToolTrace(rejected, 1, List.of(), trace::add);
            assertFalse(trace.get(0).contains(invalid));
        }
    }

    @Test
    public void rejectedCorrectionCannotExecuteToolsAndLowBudgetSkipsIt() throws Exception {
        for (String scenario : List.of("retryCalls", "mixedFirstReply", "noBudget")) {
            boolean noBudget = scenario.equals("noBudget");
            boolean mixed = scenario.equals("mixedFirstReply");
            var turns = new AtomicInteger();
            var inspect = new ToolDefinition("perception", "Inspect", Group.SENSE, ToolCapability.PERCEPTION,
                    Map.of(), null, null);
            try (var workspace = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                        .transcript(workspace.transcript()).userText("<Alice> 看看").publicChat(true)
                        .modelTools(List.of(inspect)).toolExecutor((name, arguments) -> {
                            if (!mixed) throw new AssertionError("No tools during format correction");
                            return "{\"truncated\":false}";
                        }).modelClient(new QueryModelClient() {
                            @Override public int inputBudget() {
                                return noBudget && turns.get() > 0 ? 32 : 32_000;
                            }

                            @Override public ModelTurn complete(String system, List<ChatMessage> messages) {
                                var turn = new ModelTurn();
                                int n = turns.incrementAndGet();
                                if (mixed) {
                                    if (n == 1) {
                                        turn.setText("<memory><item>internal</item></memory>");
                                        var call = new ToolCall();
                                        call.setId("unapproved");
                                        call.setName("perception");
                                        turn.setToolCalls(List.of(call));
                                    } else {
                                        turn.setText("<message>看完了</message>");
                                    }
                                    return turn;
                                }
                                if (n == 1) turn.setText("<memory><item>internal</item></memory>");
                                if (n > 1) {
                                    var call = new ToolCall();
                                    call.setId("unapproved");
                                    call.setName("perception");
                                    turn.setToolCalls(List.of(call));
                                }
                                return turn;
                            }
                        }).build());
                if (mixed) {
                    assertEquals(1, result.getPublicActions().size());
                    assertEquals(2, result.getModelTurns());
                    assertEquals("看完了", result.getAssistantText());
                } else {
                    assertEquals(PublicChatReplyType.INVALID, result.getPublicReplyType());
                    assertEquals(null, result.getAssistantText());
                    assertEquals(noBudget ? 1 : 2, result.getModelTurns());
                    assertTrue(result.getPublicActions().isEmpty());
                }
            }
        }
    }

    @Test
    public void bareContinuationAllowsExplanationWithoutAClaimedToolResult() throws Exception {
        for (boolean fabricatedReceipt : List.of(false, true)) {
            var turns = new AtomicInteger();
            var answer = "<message>我看不到你的屏幕。发言朝向也无法确认准星目标。</message><wait/>";
            try (var workspace = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                        .transcript(workspace.transcript()).userText("<Alice> 我在看哪儿？").publicChat(true)
                        .modelClient((system, messages) -> {
                            var turn = new ModelTurn();
                            turn.setText(turns.incrementAndGet() == 1 ? "<continue/>" : fabricatedReceipt
                                    ? "<message ref=\"1\" on=\"success\">已经确认了。</message>" : answer);
                            return turn;
                        }).build());
                assertEquals(2, result.getModelTurns());
                assertEquals(fabricatedReceipt ? PublicChatReplyType.INVALID : PublicChatReplyType.MESSAGE,
                        result.getPublicReplyType());
                if (!fabricatedReceipt) {
                    assertEquals("我看不到你的屏幕。发言朝向也无法确认准星目标。", result.getAssistantText());
                    assertEquals(null, result.getPublicToolIssue());
                }
                assertTrue(result.getPublicActions().isEmpty());
            }
        }
    }

    @Test
    public void publicImageCapabilityDependsOnProviderGameChannelAndPerceptionAccess() throws Exception {
        var inspect = new ToolDefinition("perception", "Inspect", Group.SENSE, ToolCapability.PERCEPTION,
                Map.of(), null, null);
        for (int bits = 0; bits < 8; bits++) {
            boolean provider = (bits & 1) != 0, channel = (bits & 2) != 0, perception = (bits & 4) != 0;
            try (var workspace = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                        .transcript(workspace.transcript()).publicChat(true).userText("<Alice> 能看图片吗？")
                        .modelTools(perception ? List.of(inspect) : List.of()).toolExecutor(new QueryToolExecutor() {
                            @Override public boolean offersImageEvidence() { return channel; }
                            @Override public String execute(String name, Map<String, Object> args) {
                                throw new AssertionError("Capability question needs no tools");
                            }
                        }).modelClient(new QueryModelClient() {
                            @Override public boolean supportsImageInput() { return provider; }
                            @Override public ModelTurn complete(String system, List<ChatMessage> messages) {
                                assertTrue(system.contains("公屏不接收玩家图片"));
                                assertEquals(provider && channel && perception, system.contains("伙伴自己视角的截图"));
                                assertEquals(!(provider && channel && perception), system.contains("没有截图通道"));
                                var turn = new ModelTurn();
                                turn.setText("<message>公屏收不到玩家截图。</message>");
                                return turn;
                            }
                        }).build());
                assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
            }
        }
    }

    @Test
    public void programTraceOmitsSourceModelTextAndReceiptBody() {
        var logs = new ArrayList<String>();
        var turn = new ModelTurn();
        turn.setText("PRIVATE_MODEL_ECHO");
        var call = new ToolCall();
        call.setName("lua_execute");
        call.setArguments(Map.of("source", "return 'PRIVATE_PROGRAM'"));
        turn.getToolCalls().add(call);
        var trace = new PublicToolTrace(turn, 1, List.of(), logs::add);
        trace.record("lua_execute", new ToolExecutionResult("lua_execute", "PRIVATE_RESULT", null));
        assertTrue(logs.toString().contains("lua_execute") && logs.toString().contains("outcome=OK"));
        assertFalse(logs.toString().contains("PRIVATE"));
    }

    @Test
    public void toolTraceNamesOnlyTheProjectedCatalogAndSafeIdentifiers() {
        var logs = new ArrayList<String>();
        var turn = new ModelTurn();
        turn.setRequestId("test-id");
        turn.setText("model line for observers");
        turn.setReasoningContent("PRIVATE_THOUGHT");
        String safeReceipt = "receipt text for log";
        for (String requested : List.of("observ_environment", "not_a_tool", "tool\ninjected", "sk_password",
                "abc".repeat(100), "玩家原话", "inspect /command")) {
            var call = new ToolCall();
            call.setName(requested);
            call.setArguments(Map.of("command", "safe_arg_value"));
            turn.getToolCalls().add(call);
        }
        turn.getToolCalls().get(0).setArguments(Map.of("command", "safe_arg_value", "token", "sk_live_secret"));
        var tool = new ToolDefinition("perception", "catalog_description", Group.SENSE,
                ToolCapability.PERCEPTION, Map.of(), null, null);
        var trace = new PublicToolTrace(turn, 2, List.of(tool), logs::add);
        trace.record("observ_environment",
                new ToolExecutionResult("perception", safeReceipt, PublicToolIssue.UNBOUND));
        trace.record("not_a_tool", new ToolExecutionResult(null, safeReceipt, PublicToolIssue.UNAVAILABLE));
        trace.stop("ANSWER_ONLY_REJECTED");
        assertTrue(logs.get(0).contains("available=[perception] requested=[observ_environment, not_a_tool, redacted"));
        assertTrue(logs.get(0).contains("model_text=model line for observers"));
        assertTrue(logs.stream().anyMatch(line -> line.contains("tool_arguments requested=observ_environment")
                && line.contains("safe_arg_value") && line.contains("\"token\":\"redacted\"")));
        int records = 0;
        for (String line : logs) {
            if (line.contains(" outcome=") && line.contains(" receipt=")) {
                records++;
                assertTrue(line.contains("receipt=" + safeReceipt));
            }
        }
        assertEquals(2, records);
        assertTrue(logs.get(logs.size() - 1).contains("stop=ANSWER_ONLY_REJECTED"));
        for (String line : logs) {
            assertTrue(line.startsWith("public_chat_tools request_id=test-id turn=2 "));
            assertTrue(!line.contains("PRIVATE_THOUGHT"));
            for (String hidden : List.of("\n", "injected", "sk_password", "abcabc", "玩家原话", "/command",
                    "sk_live_secret", "catalog_description")) {
                assertTrue(!line.contains(hidden));
            }
        }
    }

    @Test
    public void publicSelfIsChargedBeforeWritingThePlayerLine() throws Exception {
        try (var workspace = openWorkspace()) {
            var self = new PublicChatSelfResult(PublicChatBinding.UNBOUND);
            var user = "<Dev> 你是谁";
            var prompt = PublicChatProjection.preview(user, "", self);
            int cost = ConversationWindow.estimateTokens(List.of(prompt),
                    MinecraftPrompts.publicChatPrompt(List.of(), false), List.of());
            var budget = new AtomicInteger(cost - 1);
            var options = QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).publicChat(true)
                    .transcript(workspace.transcript()).userText(user).self(self).modelClient(new QueryModelClient() {
                        @Override public int inputBudget() { return budget.get(); }
                        @Override public ModelTurn complete(String system, List<ChatMessage> messages) {
                            assertTrue(ConversationWindow.estimateTokens(messages, system, List.of()) <= inputBudget());
                            assertTrue(messages.get(0).getContent().contains("UNBOUND"));
                            var answer = new ModelTurn();
                            answer.setText("<message>我是大肥鱼</message>");
                            return answer;
                        }
                    }).build();
            assertThrows(AgentException.class, () -> QueryLoop.run(options));
            assertTrue(workspace.transcript().load().isEmpty());
            budget.set(cost);
            assertEquals("我是大肥鱼", QueryLoop.run(options).getAssistantText());
        }
    }

    @Test
    public void liveEchoCheckIncludesEarlierFailedLinesAndRunsBeforeTruncation() throws Exception {
        try (var workspace = openWorkspace()) {
            var store = workspace.transcript();
            assertThrows(HttpTimeoutException.class, () -> QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty()).transcript(store)
                    .userText("<Alice> 没收到").publicChat(true)
                    .modelClient((system, messages) -> { throw new HttpTimeoutException("timeout"); })
                    .build()));
            String current = "<Bob> " + "长".repeat(256);
            for (String reply : List.of("<Alice>没收到", current)) {
                var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                        .transcript(store).userText(current).publicChat(true)
                        .modelClient((system, messages) -> {
                            assertEquals(1, messages.size());
                            var row = JsonParser.parseString(messages.get(0).getContent()).getAsJsonObject();
                            assertEquals("current_message", row.get("kind").getAsString());
                            assertEquals(current, "<" + row.get("sender").getAsString() + "> " + row.get("text").getAsString());
                            var turn = new ModelTurn();
                            turn.setText(reply);
                            return turn;
                        }).build());
                assertEquals("我没听明白，能再说具体一点吗？", result.getAssistantText());
                assertEquals(1, result.getModelTurns());
            }
            assertEquals(3, store.load().size());
            assertTrue(store.load().stream().allMatch(entry -> "user".equals(entry.getRole())));
        }
    }

    @Test
    public void publicMessagesShareOneCodePointLimitAndCheckEveryPartForEchoesBeforeTrimming() throws Exception {
        try (var workspace = openWorkspace()) {
            String current = "<Bob> " + "长".repeat(256);
            var input = QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(workspace.transcript())
                    .userText(current).publicChat(true);
            var echo = QueryLoop.run(input.modelClient((system, messages) -> {
                var turn = new ModelTurn();
                turn.setText("<message>不应发送</message><message>＜Bob＞ " + "长".repeat(256) + "</message>");
                return turn;
            }).build());
            assertEquals("我没听明白，能再说具体一点吗？", echo.getAssistantText());
            assertEquals(1, workspace.transcript().load().size());
            var reply = QueryLoop.run(input.modelClient((system, messages) -> {
                var turn = new ModelTurn();
                turn.setText("<message>第一段</message><message>" + "🌱".repeat(260) + "</message>");
                return turn;
            }).build());
            String text = reply.getAssistantText();
            assertEquals(QueryLimits.MAX_PUBLIC_REPLY_CODE_POINTS, text.codePointCount(0, text.length()));
            assertEquals("第一段\n" + "🌱".repeat(251) + "…", text);
            assertEquals(text, workspace.transcript().load().get(2).getContent().get(0).getText());
            var plain = QueryLoop.run(input.modelClient((system, messages) -> {
                var turn = new ModelTurn();
                turn.setText("来了" + "🌱".repeat(260));
                return turn;
            }).build());
            assertEquals("来了" + "🌱".repeat(253) + "…", plain.getAssistantText());
            assertEquals(1, plain.getModelTurns());
        }
    }

    @Test
    public void finalPublicAnswerCannotStartLuaOrSendAnUnconfirmedPrefix() throws Exception {
        var lua = new PublicChatLua() {
            @Override public List<CompletableFuture<LuaOutcome>> submitAll(List<String> sources) {
                throw new AssertionError("Unexpected script");
            }
            @Override public void cancelAll() {}
            @Override public void close() {}
        };
        var spoken = new ArrayList<String>();
        var delivery = new PublicChatLuaDelivery(lua, Runnable::run, spoken::add, spoken::add, () -> false);
        var inspect = new ToolDefinition("inspect", "Inspect", Group.SENSE, ToolCapability.NONE, Map.of(), null, null);
        try (var workspace = openWorkspace()) {
            var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(workspace.transcript()).userText("<Dev> 看看").publicChat(true).maxTurns(2)
                    .luaDelivery(delivery).modelTools(List.of(inspect)).toolExecutor((name, args) -> "no data")
                    .modelClient((system, messages) -> {
                        var turn = new ModelTurn();
                        if (messages.size() == 1) {
                            assertTrue(system.contains("受限 Lua"));
                            var call = new ToolCall();
                            call.setName("inspect");
                            call.setId("a");
                            turn.setToolCalls(List.of(call));
                        } else {
                            assertTrue(!system.contains("<lua") && system.contains("信息不足"));
                            turn.setText("<message>成功了</message><lua id=\"x\">return true</lua>");
                        }
                        return turn;
                    }).build());
            assertEquals(2, result.getModelTurns());
            assertEquals(PublicChatReplyType.INVALID, result.getPublicReplyType());
            assertTrue(spoken.isEmpty());
            var entries = workspace.transcript().load();
            assertEquals(2, entries.size());
            assertEquals(TranscriptStore.PUBLIC_ACTIONS, entries.get(1).getRole());
            assertTrue(entries.get(1).getContent().isEmpty());
            assertEquals("SUCCESS", entries.get(1).getActions().get(0).getStatus());
        }
    }

    @Test
    public void max_turns_emits_limit_reply() throws Exception {
        var executions = new AtomicInteger();
        QueryModelClient model = (system, conversation) -> {
            ModelTurn turn = new ModelTurn();
            ToolCall call = new ToolCall();
            call.setId("id");
            call.setName("again");
            call.setArguments(Map.of());
            turn.setToolCalls(List.of(call));
            return turn;
        };
        try (WorkspaceRoot workspace = openWorkspace()) {
            QueryLoopResult result = QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .modelClient(model)
                    .toolExecutor((name, args) -> "still going " + executions.incrementAndGet())
                    .transcript(workspace.transcript())
                    .userText("loop")
                    .maxTurns(2)
                    .build());
            assertEquals(QueryTerminalReason.MAX_TURNS, result.getReason());
            assertTrue(result.getAssistantText().contains("有限查询次数"));
            assertEquals(2, executions.get());
        }
    }

    @Test
    public void second_run_seeds_prior_transcript_into_model_conversation() throws Exception {
        List<List<ChatMessage>> conversations = new ArrayList<>();
        QueryModelClient model = (system, conversation) -> {
            conversations.add(new ArrayList<>(conversation));
            ModelTurn turn = new ModelTurn();
            turn.setText("assistant-" + conversations.size());
            return turn;
        };
        try (WorkspaceRoot workspace = openWorkspace()) {
            QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .modelClient(model)
                    .toolExecutor((name, args) -> "")
                    .transcript(workspace.transcript())
                    .userText("first")
                    .build());
            QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .modelClient(model)
                    .toolExecutor((name, args) -> "")
                    .transcript(workspace.transcript())
                    .userText("second")
                    .build());
        }
        assertEquals(2, conversations.size());
        List<ChatMessage> second = conversations.get(1);
        assertEquals(3, second.size());
        assertEquals("user", second.get(0).getRole());
        assertEquals("first", second.get(0).getContent());
        assertEquals("assistant", second.get(1).getRole());
        assertEquals("assistant-1", second.get(1).getContent());
        assertEquals("user", second.get(2).getRole());
        assertEquals("second", second.get(2).getContent());
    }

    @Test
    public void transcript_file_grows_on_disk() throws Exception {
        QueryModelClient model = (system, conversation) -> {
            ModelTurn turn = new ModelTurn();
            turn.setText("hello");
            return turn;
        };
        try (WorkspaceRoot workspace = openWorkspace()) {
            assertTrue(workspace.transcript().load().isEmpty());
            QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .modelClient(model)
                    .toolExecutor((name, args) -> "")
                    .transcript(workspace.transcript())
                    .userText("hi")
                    .build());
        }
        List<String> lines = Files.readAllLines(transcriptFile());
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("\"role\":\"user\""));
        assertTrue(lines.get(1).contains("\"role\":\"assistant\""));
    }

    private WorkspaceRoot openWorkspace() throws Exception {
        Path area = temporary.getRoot().toPath().resolve("world/mcbot-workspace");
        return WorkspaceRoot.open(area);
    }

    private Path transcriptFile() {
        return temporary.getRoot().toPath().resolve("world/mcbot-workspace/context/transcript.jsonl");
    }
}
