package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import com.google.gson.JsonParser;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatAction;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.domain.PublicActionResult;
import mcbot.agent.runtime.domain.QueryLoopResult;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.enums.PublicActionStatus;
import mcbot.agent.runtime.enums.PublicChatControl;
import mcbot.agent.runtime.enums.PublicChatParseIssue;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.PublicChatLua;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.tool.MovementReceipts;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.basic.BasicResult;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.result.append.enums.AppendPosition;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.wire.ModJson;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PublicActionsTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private static final ToolDefinition OBSERVATION = new ToolDefinition("perception", "Scene",
            Group.SENSE, ToolCapability.PERCEPTION, Map.of(), null, null);
    private static final ToolDefinition WALK = new ToolDefinition("move_to", "Pathfinding", Group.ACTION,
            ToolCapability.MOVE_TO, Map.of(), null, null);
    private static final ToolDefinition RELATIVE = new ToolDefinition("walk", "Direct walk", Group.ACTION,
            ToolCapability.WALK, Map.of(), null, null);
    private static final ToolDefinition COMMAND = new ToolDefinition(
            "run_command", "Command", Group.CHAT, ToolCapability.NONE, Map.of(), null, null);
    private static final Map<String, ToolCapability> RECEIPT_CAPABILITIES = Map.of(
            "move_to", ToolCapability.MOVE_TO,
            "walk", ToolCapability.WALK,
            "run_command", ToolCapability.COMMAND,
            "perception", ToolCapability.PERCEPTION);
    private static final ToolPolicyParam CHAT_ALL_TOOLS = new ToolPolicyParam(true, true, false);

    private static final ToolDefinition SURVEY = new ToolDefinition("survey", "Scene", Group.SENSE,
            ToolCapability.PERCEPTION, Map.of("type", "object", "required", List.of("fields", "range"),
            "properties", Map.of("fields", Map.of("type", "array", "items", Map.of("type", "string")),
                    "range", Map.of("type", "number"), "look_at", Map.of("type", "string"))), null, null);
    private static final Map<String, Object> MISSING_RANGE = Map.of("fields", List.of("nearby"));
    private static final Map<String, Object> VALID_SURVEY = Map.of("fields", List.of("nearby"), "range", 8);

    private static void observation(PublicActions actions, ToolDefinition tool, Map<String, Object> args,
            PublicToolIssue issue, boolean mcpRejected) {
        actions.reserve("", List.of(tool), 1);
        var result = new ToolExecutionResult(tool.getName(), "{\"nearby\":[]}", issue);
        result.setMcpArgumentRejected(mcpRejected);
        actions.record(PublicToolReceipts.checked(result, Map.of(tool.getName(), tool.getCapability())), args, tool);
    }

    @Test public void onlyOneVerifiedFailureIsSettledByFillingAMissingField() {
        var actions = new PublicActions(false);
        observation(actions, SURVEY, MISSING_RANGE, PublicToolIssue.INVALID_ARGUMENTS, true);
        assertTrue(actions.speechRequiresToolReceipt());
        observation(actions, SURVEY, VALID_SURVEY, null, false);
        assertNull(actions.issue());
        assertEquals(PublicToolIssue.INVALID_ARGUMENTS, actions.snapshot().get(0).getIssue());
        assertEquals(PublicActionStatus.SUCCESS, actions.snapshot().get(1).getStatus());
        observation(actions, SURVEY, MISSING_RANGE, PublicToolIssue.INVALID_ARGUMENTS, true);
        assertTrue(actions.speechRequiresToolReceipt());
        observation(actions, SURVEY, MISSING_RANGE, PublicToolIssue.INVALID_ARGUMENTS, true);
        observation(actions, SURVEY, VALID_SURVEY, null, false);
        assertTrue(actions.speechRequiresToolReceipt());
    }

    @Test public void otherFailuresAndBusinessRejectionsStayUnresolved() {
        for (var issue : List.of(PublicToolIssue.INVALID_ARGUMENTS, PublicToolIssue.UNKNOWN,
                PublicToolIssue.UNAVAILABLE, PublicToolIssue.TIMEOUT, PublicToolIssue.FAILED)) {
            var actions = new PublicActions(false);
            observation(actions, SURVEY, MISSING_RANGE, issue, false);
            observation(actions, SURVEY, VALID_SURVEY, null, false);
            assertEquals(issue, actions.issue());
        }
        for (var tool : List.of(COMMAND, WALK, RELATIVE, OBSERVATION)) {
            var actions = new PublicActions(false);
            observation(actions, tool, MISSING_RANGE, PublicToolIssue.INVALID_ARGUMENTS, true);
            observation(actions, tool, VALID_SURVEY, null, false);
            assertTrue(actions.speechRequiresToolReceipt());
        }
    }

    @Test public void sameToolAloneDoesNotProveCorrection() {
        for (Map<String, Object> invalid : List.of(VALID_SURVEY,
                Map.<String, Object>of("fields", List.of("other"), "range", "bad"),
                Map.<String, Object>of("fields", List.of(), "range", "bad"))) {
            var actions = new PublicActions(false);
            observation(actions, SURVEY, invalid, PublicToolIssue.INVALID_ARGUMENTS, true);
            observation(actions, SURVEY, VALID_SURVEY, null, false);
            assertTrue(actions.speechRequiresToolReceipt());
        }
        var actions = new PublicActions(false);
        observation(actions, SURVEY, Map.of("fields", List.of("nearby"), "look_at", "left"),
                PublicToolIssue.INVALID_ARGUMENTS, true);
        observation(actions, SURVEY, Map.of("fields", List.of("nearby"), "look_at", "left", "range", 8),
                null, false);
        assertTrue(actions.speechRequiresToolReceipt());
    }

    @Test public void sameBatchDifferentToolAndUnverifiedReceiptCannotSettleRejection() {
        var actions = new PublicActions(false);
        actions.reserve("", List.of(SURVEY), 2);
        var rejected = new ToolExecutionResult("survey", null, PublicToolIssue.INVALID_ARGUMENTS);
        rejected.setMcpArgumentRejected(true);
        actions.record(rejected, MISSING_RANGE, SURVEY);
        actions.record(new ToolExecutionResult("survey", "{\"nearby\":[]}", null), VALID_SURVEY, SURVEY);
        assertTrue(actions.speechRequiresToolReceipt());

        actions = new PublicActions(false);
        observation(actions, SURVEY, MISSING_RANGE, PublicToolIssue.INVALID_ARGUMENTS, true);
        actions.reserve("", List.of(SURVEY), 1); // A script consumes a turn without invoking any tool.
        observation(actions, SURVEY, VALID_SURVEY, null, false);
        assertTrue(actions.speechRequiresToolReceipt());

        actions = new PublicActions(false);
        observation(actions, SURVEY, MISSING_RANGE, PublicToolIssue.INVALID_ARGUMENTS, true);
        var other = new ToolDefinition("another", "Scene", Group.SENSE,
                ToolCapability.PERCEPTION, SURVEY.getInputSchema(), null, null);
        observation(actions, other, VALID_SURVEY, null, false);
        observation(actions, SURVEY, VALID_SURVEY, null, false);
        assertTrue(actions.speechRequiresToolReceipt());

        actions = new PublicActions(false);
        observation(actions, SURVEY, MISSING_RANGE, PublicToolIssue.INVALID_ARGUMENTS, true);
        actions.reserve("", List.of(SURVEY), 1);
        var bad = new ToolExecutionResult("survey", "{}", null);
        actions.record(PublicToolReceipts.checked(bad, Map.of("survey", ToolCapability.PERCEPTION)), VALID_SURVEY, SURVEY);
        assertEquals(PublicToolIssue.INVALID_ARGUMENTS, actions.issue());
    }

    private static QueryOptions.QueryOptionsBuilder query(WorkspaceRoot root) {
        return QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(root.transcript())
                .userText("<Dev> 再tp一下？").publicChat(true).modelTools(List.of(COMMAND))
                .toolExecutor((name, args) -> "{\"success\":true,\"output\":\"PRIVATE\"}");
    }

    private static ModelTurn reply(String text) {
        var turn = new ModelTurn();
        turn.setText(text);
        return turn;
    }

    private static ModelTurn command(String text) {
        var turn = calls(call("provider-id", "run_command", Map.of("param", Map.of("command", "PRIVATE"))));
        turn.setText(text);
        return turn;
    }

    private static ToolCall call(String id, String name, Map<String, Object> args) {
        var call = new ToolCall();
        call.setId(id);
        call.setName(name);
        call.setArguments(args);
        return call;
    }

    private static ModelTurn calls(ToolCall... batch) {
        var turn = reply("");
        turn.setToolCalls(List.of(batch));
        return turn;
    }

    private static ToolCall explore(int radius) {
        return call("explore-" + radius, "move_to", Map.of("explore", true, "radius", radius));
    }

    private static String moveReceipt(boolean arrived) {
        return arrived
                ? "{\"success\":true,\"outcome\":\"ARRIVED\",\"stage\":\"EXECUTION\",\"started\":true}"
                : "{\"success\":false,\"outcome\":\"UNREACHABLE\",\"stage\":\"SEARCH\",\"started\":false}";
    }

    private static String arrival(String ref) {
        return "<message tool=\"move_to\" ref=\"" + ref + "\" on=\"success\">之前没走到，这回到了！</message>";
    }

    @Test public void messageAndToolCallInOneStepSpeaksThenExecutesWithoutEnding() throws Exception {
        var spoken = new ArrayList<String>();
        var perceptionCalls = new AtomicInteger();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).userText("<Dev> 啥挡住了")
                    .modelTools(List.of(OBSERVATION)).publicProgress(spoken::add)
                    .toolExecutor((name, args) -> {
                        assertEquals("perception", name);
                        perceptionCalls.incrementAndGet();
                        return "{\"truncated\":false,\"nearby\":[]}";
                    })
                    .modelClient((system, messages) -> {
                        if (messages.size() == 1) {
                            var turn = calls(call("p1", "perception", Map.of()));
                            turn.setText("<message>让本鱼瞳瞳是啥挡路了。</message>");
                            return turn;
                        }
                        return reply("<message>头顶是石头，过不去。</message>");
                    })
                    .build());
            assertEquals(1, perceptionCalls.get());
            assertEquals(2, result.getModelTurns());
            assertEquals(List.of("让本鱼瞳瞳是啥挡路了。", "头顶是石头，过不去。"), spoken);
            assertEquals("头顶是石头，过不去。", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
            assertEquals(PublicActionStatus.SUCCESS, result.getPublicActions().get(0).getStatus());
        }
    }

    @Test public void messageOnlyWithoutToolsOrContinueEndsAfterSpeech() throws Exception {
        var spoken = new ArrayList<String>();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).publicProgress(spoken::add)
                    .modelClient((system, messages) -> reply("<message>让本鱼瞳瞳是啥挡路了。</message>")).build());
            assertEquals(1, result.getModelTurns());
            assertEquals(List.of("让本鱼瞳瞳是啥挡路了。"), spoken);
            assertEquals("让本鱼瞳瞳是啥挡路了。", result.getAssistantText());
            assertTrue(result.getPublicActions().isEmpty());
            assertNull(result.getPublicToolIssue());
        }
    }

    @Test public void continueWithoutNewToolsSpeaksOnceAndEndsAfterSecondMessage() throws Exception {
        var spoken = new ArrayList<String>();
        var calls = new AtomicInteger();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).publicProgress(spoken::add)
                    .modelTools(List.of(OBSERVATION))
                    .modelClient((system, messages) -> {
                        if (calls.incrementAndGet() == 1) {
                            return reply("<message>我再看一眼。</message><continue/>");
                        }
                        return reply("<message>还是过不去。</message>");
                    }).build());
            assertEquals(2, calls.get());
            assertEquals(2, result.getModelTurns());
            assertEquals(List.of("我再看一眼。", "还是过不去。"), spoken);
            assertEquals("还是过不去。", result.getAssistantText());
            assertTrue(result.getPublicActions().isEmpty());
        }
    }

    @Test public void repeatedUngroundedMovementClaimEndsNotExecutedWithoutPublishing() throws Exception {
        var spoken = new ArrayList<String>();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).userText("<Dev> 上来").publicProgress(spoken::add)
                    .modelTools(List.of(WALK))
                    .toolExecutor((name, args) -> "{\"outcome\":\"SUCCESS\"}")
                    .modelClient((system, messages) -> reply("<message>我这就上来。</message>")).build());
            assertEquals(2, result.getModelTurns());
            assertTrue(spoken.isEmpty());
            assertEquals(PublicToolIssue.NOT_EXECUTED, result.getPublicToolIssue());
            assertNull(result.getAssistantText());
        }
    }

    @Test public void punctuationAndEmojiCanObserveAndAnswerWithTheOriginalMessage() throws Exception {
        for (var text : List.of("?", "？？", " ！……!! ", "🐟")) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                String line = "<Dev123> " + text;
                assertSame(ToolCatalog.PUBLIC_CHAT, PublicChatQuery.policy(line));
                var attempts = new AtomicInteger();
                var result = QueryLoop.run(query(root).userText(line)
                        .modelTools(List.of(OBSERVATION, COMMAND, WALK, RELATIVE))
                        .modelClient((system, messages) -> {
                            assertTrue(system.contains("perception") && system.contains("run_command"));
                            var player = JsonParser.parseString(messages.get(0).getContent()).getAsJsonObject();
                            assertEquals(text, player.get("text").getAsString());
                            if (messages.size() == 1) {
                                if (text.equals("🐟") && !system.contains("唯一主动续轮")) return reply("<continue/>");
                                return calls(call("s", "perception", Map.of()));
                            }
                            String ref = system.substring(system.lastIndexOf('\n') + 1).split(" ")[0];
                            assertTrue(system.endsWith(ref + " perception success"));
                            return reply("<message tool=\"perception\" ref=\"" + ref
                                    + "\" on=\"success\">我刚看过了。</message>");
                        }).toolExecutor((name, args) -> {
                            assertEquals("perception", name);
                            attempts.incrementAndGet();
                            return "{\"truncated\":false,\"nearby\":[]}";
                        }).build());
                assertEquals(1, attempts.get());
                assertEquals(text.equals("🐟") ? 3 : 2, result.getModelTurns());
                assertEquals("我刚看过了。", result.getAssistantText());
                assertNull(result.getPublicToolIssue());
                assertEquals(List.of(new PublicChatAction(1, "perception", "SUCCESS", null)),
                        root.transcript().load().get(1).getActions());
            }
        }
    }

    @Test public void mixedBatchChecksResolvedNamesUnderPublicChatPolicy() throws Exception {
        var executions = new ArrayList<String>();
        var executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> args) {
                executions.add(name);
                return switch (name) {
                    case "perception" -> "{\"truncated\":false,\"nearby\":[]}";
                    case "run_command" -> "{\"success\":true,\"output\":\"ok\"}";
                    default -> moveReceipt(true);
                };
            }

            @Override public ToolExecutionResult executePublic(String name, Map<String, Object> args, Predicate<String> admit) {
                String resolved = switch (name) {
                    case "observe" -> "perception";
                    case "move-to" -> "move_to";
                    default -> "run_command";
                };
                if (!admit.test(resolved)) return new ToolExecutionResult(resolved, "", PublicToolIssue.UNAVAILABLE);
                return new ToolExecutionResult(resolved, execute(resolved, args), null);
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            assertSame(ToolCatalog.PUBLIC_CHAT, PublicChatQuery.policy("<Alice> ？"));
            var options = query(root).userText("<Alice> ？").modelTools(List.of(OBSERVATION, COMMAND, WALK))
                    .toolExecutor(executor);
            var result = QueryLoop.run(options.modelClient((system, messages) -> messages.size() == 1
                    ? calls(call("a", "observe", Map.of()), call("b", "run_commnad", Map.of()),
                            call("c", "move-to", Map.of()))
                    : reply("""
                            <message tool="perception" ref="1" on="success">看了</message>
                            <message tool="run_command" ref="2" on="success">跑了</message>
                            <message tool="move_to" ref="3" on="success">动了</message>
                            """)).build());
            assertEquals(List.of("perception", "run_command", "move_to"), executions);
            assertEquals(PublicActionStatus.SUCCESS, result.getPublicActions().get(0).getStatus());
            assertNull(result.getPublicToolIssue());
            assertEquals("看了\n跑了\n动了", result.getAssistantText());
            var lua = new PublicChatLua() {
                @Override public List<CompletableFuture<LuaOutcome>> submitAll(List<String> scripts) {
                    return List.of(CompletableFuture.completedFuture(LuaOutcome.SUCCESS));
                }
                @Override public void cancelAll() {}
                @Override public void close() {}
            };
            var delivery = new PublicChatLuaDelivery(lua, Runnable::run, line -> {}, line -> {}, () -> false);
            var script = QueryLoop.run(options.luaDelivery(delivery).modelClient((system, messages) -> {
                assertTrue(system.contains("<lua"));
                return reply("""
                        <lua id="a">assert(true)</lua>
                        <message lua="a" on="success">脚本好了</message>
                        """);
            }).build());
            assertNull(script.getPublicToolIssue());
            assertEquals("脚本好了", script.getAssistantText());
            assertEquals("lua", script.getPublicActions().get(0).getTool());
            assertEquals(PublicActionStatus.SUCCESS, script.getPublicActions().get(0).getStatus());
        }
    }

    @Test public void planningRejectionAndZeroMovementArrivalRemainDistinctInLaterHistory() throws Exception {
        for (String outcome : List.of("ARRIVED", "UNREACHABLE", "OUT_OF_RANGE", "CANCELLED", "UNBOUND", "BINDING_CHANGED")) {
            boolean arrived = outcome.equals("ARRIVED");
            boolean range = outcome.equals("OUT_OF_RANGE");
            boolean goal = outcome.equals("UNREACHABLE") || range;
            String status = arrived ? "SUCCESS" : outcome.equals("CANCELLED") ? "INTERRUPTED" : "FAILED";
            String stage = arrived ? "EXECUTION" : goal ? "GOAL" : "REQUEST";
            String reason = goal ? ",\"stop_reason\":\"" + (range ? "OUT_OF_RANGE" : "BLOCK_CLEARANCE") + "\"" : "";
            String seen = arrived || goal ? """
                    ,"origin":{"x":%1$s,"y":63,"z":3},"final_feet":{"x":%1$s,"y":63,"z":3}
                    """.formatted(arrived ? 12345.5 : 98765.5) : "";
            var world = temporary.newFolder().toPath();
            try (var root = WorkspaceRoot.open(world)) {
                var result = QueryLoop.run(query(root).userText("<Dev> 去指定坐标").modelTools(List.of(WALK))
                        .toolExecutor((name, args) -> "{\"success\":" + arrived + ",\"outcome\":\"" + outcome
                                + "\",\"stage\":\"" + stage + "\",\"started\":false,\"actual_displacement\":0"
                                + ",\"secret\":\"PRIVATE\",\"blocked\":[\"BLOCK_CLEARANCE\"],\"expanded\":0" + seen + reason + "}")
                        .modelClient((system, messages) -> {
                            if (messages.size() == 1) {
                                return calls(call("provider-private", "move_to", Map.of("x", 12345.5, "y", 63, "z", 3)));
                            }
                            var receipt = messages.get(messages.size() - 1);
                            assertEquals("provider-private", receipt.getToolCallId());
                            assertEquals("move_to", receipt.getName());
                            assertTrue(receipt.getContent().contains(stage));
                            var facts = JsonParser.parseString(receipt.getContent()).getAsJsonObject();
                            assertEquals(arrived || goal, facts.has("origin"));
                            assertEquals(arrived || goal, facts.has("final_feet"));
                            if (arrived || goal) assertEquals(facts.get("origin"), facts.get("final_feet"));
                            assertFalse(facts.has("horizontal_contact") || facts.has("blocked") || facts.has("secret"));
                            assertFalse(facts.has("selected_target") || facts.has("previous_target"));
                            String ref = system.substring(system.lastIndexOf('\n') + 1).split(" ")[0];
                            return reply(arrival(ref));
                        }).build());
                assertEquals("之前没走到，这回到了！", result.getAssistantText());
                var action = result.getPublicActions().get(0);
                assertEquals(status, action.getStatus().name());
                assertEquals(outcome, action.getMovement().getOutcome());
                assertFalse(action.getMovement().isStarted());
                if (goal) {
                    assertNull(result.getPublicToolIssue());
                }
            }
            try (var root = WorkspaceRoot.open(world)) {
                var action = root.transcript().load().get(1).getActions().get(0);
                assertEquals(stage, action.getMovement().getStage());
                assertEquals(status, action.getStatus());
                QueryLoop.run(query(root).userText("<Dev> ？").modelClient((system, messages) -> {
                    String history = messages.get(0).getContent();
                    assertTrue(history.contains("move_to") && history.contains(status) && history.contains(outcome));
                    assertFalse(history.contains("12345.5") || history.contains("98765.5")
                            || history.contains("provider-private") || history.contains("PRIVATE"));
                    assertFalse(system.contains("move_to"));
                    return reply("怎么啦？");
                }).build());
            }
        }
    }

    @Test public void legacyArchivedCollisionStopReasonStillValidatesAndPresentsGoalLanding() {
        var facts = MovementReceipts.readSummary(ToolCapability.MOVE_TO, """
                {"success":false,"outcome":"UNREACHABLE","stage":"GOAL","started":false,"actual_displacement":0,\
                "stop_reason":"COLLISION"}
                """);
        assertNotNull(facts);
        assertEquals("COLLISION", facts.getStopReason());
        var action = new PublicActionResult(1, "move_to", PublicActionStatus.FAILED, PublicToolIssue.WALK_FAILED, facts);
        var result = new QueryLoopResult();
        result.setPublicToolIssue(PublicToolIssue.WALK_FAILED);
        result.setPublicActions(List.of(action));
        String notice = PublicActions.notice(result);
        assertTrue(notice.contains("目标未通过落脚检查"));
        assertFalse(notice.contains("COLLISION"));
    }

    @Test public void movementIntentsUseOnlyTheNewToolAndKnowWhatItsSuccessMeans() throws Exception {
        for (String mode : List.of("explore", "direct", "reference")) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var executed = new ArrayList<String>();
                var args = new ArrayList<Map<String, Object>>();
                String name = "move_to";
                String request = switch (mode) {
                    case "explore" -> "动俩下";
                    case "direct" -> "保持视角右偏37度走两格";
                    default -> "去刚才看到的树旁边";
                };
                var result = QueryLoop.run(query(root).userText("<Dev> " + request)
                        .modelTools(List.of(WALK, OBSERVATION))
                        .toolExecutor((tool, arguments) -> {
                            executed.add(tool);
                            args.add(arguments);
                            return switch (tool) {
                                case "perception" -> """
                                        {"truncated":false,"nearby":[],"landmarks":[{"reference_id":"opaque-ref","direction":"LEFT","distance":3}]}
                                        """;
                                default -> "direct".equals(mode) ? """
                                        {"success":true,"outcome":"ARRIVED","stage":"EXECUTION","started":true,
                                         "actual_displacement":1.93,"requested_distance":2}
                                        """ : moveReceipt(true);
                            };
                        })
                        .modelClient((system, messages) -> {
                            assertTrue(system.contains("perception"));
                            assertFalse(system.contains("explore=true") || system.contains("reference_id"));
                            assertFalse(system.contains("walk_to") || system.contains("walk_relative"));
                            if (messages.size() == 1) {
                                return switch (mode) {
                                    case "direct" -> calls(call("first", name, Map.of("direction", "right", "distance", 2)));
                                    case "reference" -> calls(call("seen", "perception", Map.of("sections", List.of("visible"))));
                                    default -> calls(call("first", name, Map.of("explore", true)));
                                };
                            }
                            if (mode.equals("reference") && executed.size() == 1) {
                                assertTrue(messages.get(messages.size() - 1).getContent().contains("opaque-ref"));
                                return calls(call("go", name, Map.of("reference_id", "opaque-ref")));
                            }
                            String ref = system.substring(system.lastIndexOf('\n') + 1).split(" ")[0];
                            return reply("<message tool=\"" + name + "\" ref=\"" + ref
                                    + "\" on=\"success\">到了</message>");
                        }).build());
                assertNull(result.getPublicToolIssue());
                assertEquals(mode.equals("reference") ? List.of("perception", name) : List.of(name), executed);
                if (mode.equals("explore")) assertEquals(List.of(Map.of("explore", true)), args);
                if (mode.equals("direct")) assertEquals(List.of(Map.of("direction", "right", "distance", 2)), args);
                assertFalse(root.transcript().load().get(1).getActions().toString().contains("opaque-ref"));
            }
        }
    }

    @Test public void oneVerifiedArrivalPublishesOrdinarySpeechOnceAndReplaysOnlyAsHistory() throws Exception {
        String text = "追上了，四十多格带爬八个高度，本鱼气都不喘。你再跑远点试试？";
        String tagged = "<message>" + text + "</message>";
        for (boolean observe : List.of(false, true)) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var turns = new AtomicInteger();
                var executed = new ArrayList<String>();
                var result = QueryLoop.run(query(root).userText("<Dev> 追上我").modelTools(List.of(OBSERVATION, WALK))
                        .toolExecutor((tool, args) -> {
                            executed.add(tool);
                            if ("perception".equals(tool)) return "{\"nearby\":[]}";
                            return """
                                    {"success":true,"outcome":"ARRIVED","stage":"EXECUTION","started":true,
                                     "actual_displacement":41.02,"origin":{"x":0,"y":64,"z":0},
                                     "final_feet":{"x":40.23,"y":72,"z":0}}
                                    """;
                        })
                        .modelClient((system, messages) -> {
                            int turn = turns.incrementAndGet();
                            if (observe && turn == 1) return calls(call("see", "perception", Map.of()));
                            if (turn == (observe ? 2 : 1)) {
                                return calls(call("move", "move_to", Map.of("x", 40.23, "y", 72, "z", 0)));
                            }
                            return reply(observe ? text : tagged);
                        }).build());
                assertEquals(text, result.getAssistantText());
                assertNull(result.getPublicToolIssue());
                assertEquals(observe ? List.of("perception", "move_to") : List.of("move_to"), executed);
                assertEquals(executed.size() + 1, turns.get());
                assertEquals(turns.get(), result.getModelTurns());
                var saved = root.transcript().load().get(1);
                assertEquals(executed.size(), saved.getActions().size());
                var move = saved.getActions().get(executed.size() - 1);
                assertEquals(Integer.valueOf(executed.size()), move.getSequence());
                assertEquals("ARRIVED", move.getMovement().getOutcome());
                assertEquals(41.02, move.getMovement().getActualDisplacement(), 0.001);

                var next = QueryLoop.run(query(root).userText("<Dev> 刚才呢？").modelTools(List.of(WALK))
                        .modelClient((system, messages) -> {
                            assertTrue(messages.get(0).getContent().contains("ARRIVED"));
                            assertEquals(tagged, messages.get(1).getContent());
                            assertFalse(system.contains("\naction_results\n"));
                            return reply(arrival(move.getSequence().toString()));
                        }).build());
                assertTrue(next.getPublicActions().isEmpty());
                assertNull(next.getAssistantText());
                assertEquals(PublicToolIssue.INVALID_RECEIPT, next.getPublicToolIssue());
            }
        }
    }

    @Test public void failedMovementPublishesAMessageWithoutReceiptAttributes() throws Exception {
        for (String receipt : List.of(moveReceipt(false), """
                {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":true,"actual_displacement":0.42}
                """, "{\"success\":true}")) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var result = QueryLoop.run(query(root).modelTools(List.of(WALK)).userText("<Dev> 走走看")
                        .toolExecutor((name, args) -> receipt)
                        .modelClient((system, messages) -> messages.size() == 1
                                ? calls(explore(2)) : reply("<message>到了</message>")).build());
                assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
                assertEquals("到了", result.getAssistantText());
                assertNull(result.getPublicToolIssue());
                assertEquals(receipt.contains("outcome") ? PublicToolIssue.WALK_FAILED : PublicToolIssue.UNKNOWN,
                        result.getPublicActions().get(0).getIssue());
                assertEquals(2, result.getModelTurns());
                assertEquals(1, result.getPublicActions().size());
            }
        }
    }

    @Test public void numericReceiptsMustReportTheLatestSuccessfulMove() throws Exception {
        for (String ref : List.of("1", "2", "")) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var turns = new AtomicInteger();
                var result = QueryLoop.run(query(root).userText("<Dev> 多走俩圈").modelTools(List.of(WALK))
                        .toolExecutor((tool, args) -> moveReceipt(true))
                        .modelClient((system, messages) -> switch (turns.incrementAndGet()) {
                            case 1 -> calls(explore(2));
                            case 2 -> calls(explore(3));
                            default -> reply(ref.isEmpty() ? "<message>两段都走到了。</message>"
                                    : "<message ref=\"" + ref + "\" on=\"success\">两段都走到了。</message>");
                        }).build());
                assertEquals(3, result.getModelTurns());
                assertEquals(2, result.getPublicActions().size());
                assertEquals("两段都走到了。", result.getAssistantText());
                assertNull(result.getPublicToolIssue());
            }
        }
    }

    @Test public void timeoutCannotPromoteAnEarlierArrivalToTheLatestMove() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).modelTools(List.of(WALK))
                    .toolExecutor(new QueryToolExecutor() {
                        public String execute(String name, Map<String, Object> args) {
                            throw new AssertionError();
                        }
                        public ToolExecutionResult executePublic(String name, Map<String, Object> args) {
                            return args.get("radius").equals(2)
                                    ? new ToolExecutionResult(name, moveReceipt(true), null)
                                    : new ToolExecutionResult(name, "", PublicToolIssue.TIMEOUT);
                        }
                    }).modelClient((system, messages) -> messages.size() == 1
                            ? calls(explore(2), explore(3)) : reply(arrival("1"))).build());
            assertEquals("之前没走到，这回到了！", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
            assertNull(result.getPublicActions().get(1).getMovement());
            assertEquals(PublicToolIssue.TIMEOUT, result.getPublicActions().get(1).getIssue());
        }
    }

    @Test public void explorationRecoveryRequiresItsOwnLatestReceiptAndRetainsEarlierFailures() throws Exception {
        for (String mode : List.of("valid", "short", "plain", "forged", "wrongTool", "wrongStatus", "earlier")) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var refs = new ArrayList<String>();
                var result = QueryLoop.run(query(root).userText("<Dev> 随便动动").modelTools(List.of(WALK))
                        .toolExecutor((name, args) -> moveReceipt(args.get("radius").equals(1)))
                        .modelClient((system, messages) -> {
                            if (!system.contains("\naction_results\n")) return calls(explore(3));
                            String ref = system.substring(system.lastIndexOf('\n') + 1).split(" ")[0];
                            refs.add(ref);
                            if (refs.size() < 3) return calls(explore(3 - refs.size()));
                            return reply(switch (mode) {
                                case "short" -> "<message ref=\"3\" on=\"success\">之前没走到，这回到了！</message>";
                                case "plain" -> "全到了";
                                case "forged" -> arrival("forged");
                                case "wrongTool" -> arrival(ref).replace("move_to", "walk");
                                case "wrongStatus" -> arrival(ref).replace("success", "failed");
                                case "earlier" -> arrival(refs.get(0));
                                default -> arrival(ref);
                            });
                        }).build());
                assertNull(result.getPublicToolIssue());
                assertEquals(mode.equals("plain") ? "全到了" : "之前没走到，这回到了！", result.getAssistantText());
                var saved = root.transcript().load().get(1);
                assertEquals(List.of("UNREACHABLE", "UNREACHABLE", "ARRIVED"),
                        saved.getActions().stream().map(action -> action.getMovement().getOutcome()).toList());
                assertEquals(List.of(1, 2, 3), saved.getActions().stream().map(PublicChatAction::getSequence).toList());
            }
        }
    }

    @Test public void failedMovementReceiptWithFollowUpPublishesRoleSpeechNotOnlyNotice() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).modelTools(List.of(WALK))
                    .userText("<Dev> 朝前走两格")
                    .toolExecutor((tool, args) -> """
                            {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":true,
                             "forward_progress":0.42,"actual_displacement":0.42,"requested_distance":2,
                             "stop_reason":"NO_SUPPORT"}
                            """)
                    .modelClient((system, messages) -> {
                        if (messages.size() == 1) {
                            return calls(call("w", "move_to", Map.of("direction", "forward", "distance", 2)));
                        }
                        String ref = system.substring(system.lastIndexOf('\n') + 1).split(" ")[0];
                        return reply("<message tool=\"move_to\" ref=\"" + ref + "\" on=\"failed\">只挪了一点点。</message>"
                                + "<message>要我再试吗？</message>");
                    }).build());
            assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
            assertEquals("只挪了一点点。\n要我再试吗？", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
            var entry = root.transcript().load().get(1);
            assertEquals("assistant", entry.getRole());
            assertTrue(entry.getContent().get(0).getText().contains("只挪了一点点"));
            assertEquals("PARTIAL", entry.getActions().get(0).getMovement().getOutcome());
        }
    }

    @Test public void walkFailurePublishesPlainOrTaggedSpeechInsteadOfAWalkNotice() throws Exception {
        for (String speech : List.of("<message>前面太高，过不去。</message>", "前面太高。过不去。", "前面太高，过不去。")) {
            String expected = speech.startsWith("<") ? "前面太高，过不去。" : speech;
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var turns = new AtomicInteger();
                var result = QueryLoop.run(query(root).modelTools(List.of(WALK)).userText("<Dev> 上来")
                        .toolExecutor((tool, args) -> """
                                {"success":false,"outcome":"UNREACHABLE","stage":"SEARCH","started":false,
                                 "stop_reason":"TOO_HIGH"}
                                """)
                        .modelClient((system, messages) -> {
                            if (turns.incrementAndGet() == 1) {
                                return calls(call("go", "move_to", Map.of("reference_id", "sender")));
                            }
                            assertFalse(system.contains("不要把那句发到公屏"));
                            assertFalse(system.contains("刚才那段不是给玩家的话"));
                            return reply(speech);
                        }).build());
                assertEquals(2, turns.get());
                assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
                assertEquals(expected, result.getAssistantText());
                assertNull(result.getPublicToolIssue());
                assertEquals(PublicToolIssue.WALK_FAILED, result.getPublicActions().get(0).getIssue());
                assertFalse(result.getAssistantText().contains(PublicToolIssue.NO_ANSWER.getNotice()));
                var entry = root.transcript().load().get(1);
                assertEquals("assistant", entry.getRole());
                assertTrue(entry.getContent().get(0).getText().contains("前面太高"));
            }
        }
    }

    @Test public void blockedDraftAfterToolsRewritesOnceWithoutNoAnswer() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var turns = new AtomicInteger();
            var result = QueryLoop.run(query(root).modelTools(List.of(WALK)).userText("<Dev> 上来")
                    .toolExecutor((tool, args) -> """
                            {"success":false,"outcome":"UNREACHABLE","stage":"SEARCH","started":false,
                             "stop_reason":"TOO_HIGH"}
                            """)
                    .modelClient((system, messages) -> switch (turns.incrementAndGet()) {
                        case 1 -> calls(call("go", "move_to", Map.of("reference_id", "sender")));
                        case 2 -> reply("原因：前面太高。");
                        case 3 -> {
                            assertTrue(system.contains("给玩家的话没有放进 <message>"));
                            assertTrue(system.contains("只根据已有回执说明"));
                            assertTrue(system.contains("缺回执不能说成已经做成"));
                            assertTrue(system.contains("不要伪造玩家发言"));
                            assertEquals(1, messages.stream().filter(row -> "user".equals(row.getRole())).count());
                            assertTrue(messages.stream().anyMatch(row -> row.getContent() != null
                                    && row.getContent().contains("current_message")
                                    && row.getContent().contains("上来")));
                            assertFalse(messages.toString().contains("原因：前面太高。"));
                            yield reply("思考过程：还是不行");
                        }
                        default -> throw new AssertionError("extra turn");
                    }).build());
            assertEquals(3, turns.get());
            assertNull(result.getAssistantText());
            assertEquals(PublicChatReplyType.INVALID, result.getPublicReplyType());
            assertEquals(PublicToolIssue.WALK_FAILED, result.getPublicToolIssue());
            assertFalse(PublicActions.notice(result).contains("没有给出有效的结果说明"));
        }
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var turns = new AtomicInteger();
            var result = QueryLoop.run(query(root).modelTools(List.of(WALK)).userText("<Dev> 上来")
                    .toolExecutor((tool, args) -> moveReceipt(false))
                    .modelClient((system, messages) -> switch (turns.incrementAndGet()) {
                        case 1 -> calls(call("go", "move_to", Map.of("reference_id", "sender")));
                        case 2 -> reply("[tool error: walk failed]");
                        default -> {
                            assertTrue(system.contains("给玩家的话没有放进 <message>"));
                            yield reply("<message>前面太高，过不去。</message>");
                        }
                    }).build());
            assertEquals(3, turns.get());
            assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
            assertEquals("前面太高，过不去。", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
        }
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var turns = new AtomicInteger();
            var result = QueryLoop.run(query(root).modelTools(List.of(OBSERVATION)).userText("<Dev> 看看")
                    .toolExecutor((tool, args) -> "{\"truncated\":false,\"nearby\":[]}")
                    .modelClient((system, messages) -> switch (turns.incrementAndGet()) {
                        case 1 -> calls(call("see", "perception", Map.of()));
                        case 2 -> reply("{\"kind\":\"history_actions\"}");
                        case 3 -> reply("思考过程：还是分析");
                        default -> throw new AssertionError("extra turn");
                    }).build());
            assertEquals(3, turns.get());
            assertNull(result.getAssistantText());
            assertNull(result.getPublicToolIssue());
            assertEquals(PublicChatReplyType.INVALID, result.getPublicReplyType());
            assertEquals(PublicChatReplyFormat.BLOCKED, result.getPublicReplyFormat());
            assertNotEquals(PublicToolIssue.NO_ANSWER, result.getPublicToolIssue());
        }
    }

    @Test public void partialAndPreciseFailuresAllowDifferentFollowUpRequests() throws Exception {
        for (boolean direct : List.of(false, true)) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var attempts = new ArrayList<String>();
                var steps = new AtomicInteger();
                var result = QueryLoop.run(query(root).modelTools(List.of(WALK))
                        .userText(direct ? "<Dev> 向右走两格" : "<Dev> 到 10 64 10")
                        .toolExecutor((tool, args) -> {
                            attempts.add(tool);
                            return direct ? """
                                    {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":true,
                                     "forward_progress":0.25,"actual_displacement":0.27,
                                     "requested_distance":2,"stop_reason":"BLOCK_CLEARANCE"}
                                    """ : moveReceipt(false);
                        })
                        .modelClient((system, messages) -> switch (steps.incrementAndGet()) {
                            case 1 -> direct ? calls(call("walk", "move_to", Map.of("direction", "right", "distance", 2)))
                                    : calls(call("precise", "move_to", Map.of("x", 10, "y", 64, "z", 10)));
                            case 2 -> direct ? calls(call("other", "move_to", Map.of("direction", "forward", "distance", 2)))
                                    : calls(explore(3));
                            default -> reply("<message>我撞到墙了，但已经到了。</message>");
                        }).build());
                assertEquals(List.of("move_to", "move_to"), attempts);
                assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
                assertEquals("我撞到墙了，但已经到了。", result.getAssistantText());
                assertNull(result.getPublicToolIssue());
                var actions = root.transcript().load().get(1).getActions();
                assertEquals(2, actions.size());
                assertEquals(direct ? "PARTIAL" : "UNREACHABLE", actions.get(0).getMovement().getOutcome());
                assertEquals("WALK_FAILED", actions.get(1).getIssue());
                if (direct) assertEquals(0.27, actions.get(0).getMovement().getActualDisplacement(), 0.001);
            }
        }
    }

    @Test public void identicalWalkAfterPartialExecutesForTheRemainderAndReportsBothAttempts() throws Exception {
        var distances = new ArrayList<Double>();
        var requests = new AtomicInteger();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).userText("<Dev> 多试几次").modelTools(List.of(WALK)).maxTurns(3)
                    .modelClient((system, messages) -> {
                        int turn = requests.incrementAndGet();
                        if (turn <= 2) {
                            return calls(call("w" + turn, "move_to", Map.of("direction", "forward", "distance", 4)));
                        }
                        assertTrue(system.contains("只能依据本轮已有的工具回执"));
                        assertEquals("w1", messages.get(2).getToolCallId());
                        assertEquals("w2", messages.get(4).getToolCallId());
                        String ref = system.substring(system.lastIndexOf('\n') + 1).split(" ")[0];
                        return reply("<message tool=\"move_to\" ref=\"" + ref + "\" on=\"failed\">试了两次，没走完。</message>");
                    })
                    .toolExecutor((name, args) -> {
                        distances.add(((Number) args.get("distance")).doubleValue());
                        return """
                                {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":true,
                                 "forward_progress":0.416,"requested_distance":%s,"stop_reason":"NO_SUPPORT"}
                                """.formatted(args.get("distance"));
                    }).build());
            assertEquals(List.of(4d, 3.584d), distances);
            assertEquals(3, requests.get());
            assertEquals(2, result.getPublicActions().size());
            assertTrue(result.getPublicActions().stream().allMatch(a -> a.getIssue() == PublicToolIssue.WALK_FAILED));
            assertEquals("试了两次，没走完。", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
        }
    }

    @Test public void oversizedWalkRetryIsCappedToRemainingDistance() throws Exception {
        var distances = new ArrayList<Double>();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(query(root).userText("<Dev> 继续").modelTools(List.of(WALK))
                    .toolExecutor((name, args) -> {
                        distances.add(((Number) args.get("distance")).doubleValue());
                        return distances.size() == 1 ? """
                                {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":true,
                                 "forward_progress":1.5,"requested_distance":4,"stop_reason":"BLOCK_CLEARANCE"}
                                """ : moveReceipt(true);
                    }).modelClient((system, messages) -> switch (distances.size()) {
                        case 0 -> calls(call("a", "move_to", Map.of("direction", "forward", "distance", 4)));
                        case 1 -> calls(call("b", "move_to", Map.of("direction", "forward", "distance", 5)));
                        default -> reply("<message>走完了。</message>");
                    }).build());
            assertEquals(List.of(4d, 2.5d), distances);
        }
    }

    @Test public void walkRetryCapsDistanceAfterPartialProgress() throws Exception {
        var distances = new ArrayList<Double>();
        var steps = new AtomicInteger();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(query(root).userText("<Dev> 继续走").modelTools(List.of(WALK))
                    .toolExecutor((name, args) -> {
                        distances.add(((Number) args.get("distance")).doubleValue());
                        return steps.get() == 1 ? """
                                {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":true,
                                 "forward_progress":1.5,"requested_distance":4,"stop_reason":"BLOCK_CLEARANCE"}
                                """ : moveReceipt(true);
                    }).modelClient((system, messages) -> switch (steps.incrementAndGet()) {
                        case 1 -> calls(call("a", "move_to", Map.of("direction", "forward", "distance", 4)));
                        case 2 -> calls(call("b", "move_to", Map.of("direction", "forward", "distance", 2.5)));
                        default -> reply("<message>走完了。</message>");
                    }).build());
            assertEquals(List.of(4d, 2.5d), distances);
        }
    }

    @Test public void repeatedMovementUsesTotalTurnBudgetAndKeepsLastTurnAnswerOnly() throws Exception {
        var executions = new AtomicInteger();
        var modelTurns = new AtomicInteger();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).userText("<Dev> 一直走").modelTools(List.of(WALK))
                    .maxTurns(8)
                    .toolExecutor((name, args) -> {
                        executions.incrementAndGet();
                        double requested = ((Number) args.get("distance")).doubleValue();
                        return """
                                {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":true,
                                 "forward_progress":0.1,"requested_distance":%s,"stop_reason":"NO_SUPPORT"}
                                """.formatted(requested);
                    }).modelClient((system, messages) -> {
                        int turn = modelTurns.incrementAndGet();
                        return calls(call("w" + turn, "move_to", Map.of("direction", "forward", "distance", 4)));
                    }).build());
            assertEquals(8, modelTurns.get());
            assertEquals(QueryTerminalReason.MAX_TURNS, result.getReason());
            assertEquals(7, executions.get());
            assertEquals(7, result.getPublicActions().size());
            assertTrue(result.getPublicActions().stream()
                    .allMatch(a -> "move_to".equals(a.getTool()) && a.getIssue() == PublicToolIssue.WALK_FAILED));
        }
    }

    private static final String PARTIAL_TRIP = """
            {"success":false,"outcome":"PARTIAL","stage":"GOAL","started":true,
             "actual_displacement":5,"requested_distance":6,"stop_reason":"UNSUPPORTED",
             "origin":{"x":0,"y":64,"z":0},"final_feet":{"x":3,"y":68,"z":0},
             "original_target":{"x":6,"y":64,"z":0},"remaining_distance":5}
            """;

    @Test public void terrainEvidenceRulesSurviveFailedMovementAndTheAnswerOnlyTurn() throws Exception {
        for (String reason : List.of("NO_SUPPORT", "UNSUPPORTED")) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var executed = new ArrayList<String>();
                var result = QueryLoop.run(query(root).userText("<Dev> 往前走六格，走不过去看看是不是有沟")
                        .modelTools(List.of(WALK, OBSERVATION, RELATIVE)).maxTurns(4)
                        .toolExecutor((tool, args) -> {
                            executed.add(tool);
                            if ("move_to".equals(tool)) return PARTIAL_TRIP.replace("UNSUPPORTED", reason);
                            if (List.of("body", "nearby").equals(args.get("sections"))) {
                                return "{\"body\":{},\"nearby\":[]}";
                            }
                            assertEquals(Map.of("sections", List.of("visible", "environment")), args);
                            return """
                                    {"truncated":false,"visible_blocks":[{"type_key":"minecraft:grass_block"}],
                                     "environment":{"sample_only":true,"surface":{"columns":8,"relief":0}}}
                                    """;
                        }).modelClient((system, messages) -> {
                            String last = messages.get(messages.size() - 1).getContent();
                            if (executed.isEmpty()) {
                                assertFalse(system.contains("可用 walk"));
                                return calls(call("move", "move_to", Map.of("direction", "forward", "distance", 6)));
                            }
                            assertTrue(system.contains("不要把局部证据推广为全程结论"));
                            assertTrue(system.contains("move_to failed"));
                            if (executed.size() == 1) {
                                assertTrue(last.contains(reason));
                                return calls(call("body", "perception", Map.of("sections", List.of("body", "nearby"))));
                            }
                            if (executed.size() == 2) {
                                assertTrue(last.contains("nearby"));
                                assertTrue(system.contains("参数与可见性规则见 perception 工具说明"));
                                return calls(call("ground", "perception",
                                        Map.of("sections", List.of("visible", "environment"))));
                            }
                            assertTrue(last.contains("\"columns\":8") && last.contains("grass_block"));
                            assertTrue(system.contains("移动进展与失败按移动工具回执字段说明"));
                            assertTrue(system.contains("不能沉默、继续、再次请求工具"));
                            return reply("<message ref=\"1\" on=\"failed\">没走到。附近几处地面平坦，前面有没有沟还不确定。</message>");
                        }).build());
                assertNull(result.getPublicToolIssue());
                assertEquals(List.of("move_to", "perception", "perception"), executed);
                assertEquals(4, result.getModelTurns());
            }
        }
    }

    @Test public void partialTripsKeepMeasuredDistanceAcrossChecksAndCapOnlyAnExistingDirectedRetry() {
        for (String stage : List.of("GOAL", "SEARCH", "SAMPLING", "EXECUTION")) {
            var result = PublicToolReceipts.checked(new ToolExecutionResult("move_to",
                    PARTIAL_TRIP.replace("GOAL", stage), null), RECEIPT_CAPABILITIES);
            assertEquals(PublicToolIssue.WALK_FAILED, result.getIssue());
            assertEquals(result, PublicToolReceipts.checked(result, RECEIPT_CAPABILITIES));
            var facts = result.getMovement().getFacts();
            assertEquals(5., facts.getRemainingDistance(), 0.);
            assertEquals(6., result.getMovement().getOriginalTarget().x(), 0.);
            String summary = MovementReceipts.projectSummary(facts);
            assertEquals(facts, MovementReceipts.readSummary(ToolCapability.MOVE_TO, summary));
            assertNull(MovementReceipts.readSummary(ToolCapability.WALK, summary));
            assertNull(MovementReceipts.read(ToolCapability.MOVE_TO, summary));
            assertNull(MovementReceipts.read(ToolCapability.WALK, result.getText()));
            var actions = new PublicActions(false);
            actions.reserve("", List.of(WALK), 1);
            Map<String, Object> requested = Map.of("direction", "right", "distance", 6);
            actions.record(result, requested);
            assertEquals(5., actions.normalizeMovementArgs("move_to", requested).get("distance"));
            var shorter = Map.<String, Object>of("direction", "right", "distance", 2);
            assertSame(shorter, actions.normalizeMovementArgs("move_to", shorter));
            var different = Map.<String, Object>of("direction", "left", "distance", 6);
            assertSame(different, actions.normalizeMovementArgs("move_to", different));
        }
    }

    @Test public void incompleteOrContradictoryPartialTripsNeverProduceEvidence() {
        for (var field : List.of("origin", "final_feet", "original_target", "remaining_distance",
                "actual_displacement", "stop_reason")) {
            var damaged = ModJson.parseObject(PARTIAL_TRIP);
            damaged.remove(field);
            assertNull(field, MovementReceipts.read(ToolCapability.MOVE_TO, damaged.toString()));
            damaged.add(field, null);
            assertNull(field, MovementReceipts.read(ToolCapability.MOVE_TO, damaged.toString()));
        }
        for (String invalid : List.of(
                PARTIAL_TRIP.replace("GOAL", "START"), PARTIAL_TRIP.replace("GOAL", "REQUEST"),
                PARTIAL_TRIP.replace("true", "false"), PARTIAL_TRIP.replace("false", "true"),
                PARTIAL_TRIP.replace("PARTIAL", "BLOCKED"), PARTIAL_TRIP.replace("UNSUPPORTED", "APPROACHED"),
                PARTIAL_TRIP.replace("UNSUPPORTED", "PARTIAL"), PARTIAL_TRIP.replace("UNSUPPORTED", ""),
                PARTIAL_TRIP.replace("displacement\":5", "displacement\":0"),
                PARTIAL_TRIP.replace("\"x\":6", "\"x\":6,\"x\":7"),
                PARTIAL_TRIP.replace("remaining_distance\":5", "remaining_distance\":5,\"remaining_distance\":5"),
                PARTIAL_TRIP.replace("remaining_distance\":5", "remaining_distance\":1e999"),
                PARTIAL_TRIP.replace("remaining_distance\":5", "remaining_distance\":\"5\""),
                PARTIAL_TRIP.replace("remaining_distance\":5", "remaining_distance\":0"),
                PARTIAL_TRIP.replace("remaining_distance\":5", "remaining_distance\":-0.1"))) {
            var checked = PublicToolReceipts.checked(new ToolExecutionResult("move_to", invalid, null));
            assertEquals(invalid, PublicToolIssue.UNKNOWN, checked.getIssue());
            assertNull(checked.getMovement());
        }
    }

    @Test public void invalidOrContradictoryMovementReceiptsCannotProveSuccess() {
        for (String raw : List.of("ARRIVED", "{}", "{\"success\":true}", "{\"outcome\":\"ARRIVED\"}",
                moveReceipt(true).replace("EXECUTION", "SEARCH"),
                moveReceipt(true).replace("true", "\"true\""),
                moveReceipt(true).replace("ARRIVED", "COMPLETED"),
                moveReceipt(true).replace("ARRIVED", "STUCK"),
                moveReceipt(false).replace("UNREACHABLE", "UNKNOWN_CODE"),
                moveReceipt(false).replace("UNREACHABLE", "ARRIVED"),
                moveReceipt(false).replace("\"stage\"", "\"outcome\":\"FAILED\",\"stage\""),
                moveReceipt(false).replace("\"started\"","\"actual_displacement\":-0.0001,\"started\""),
                moveReceipt(false).replace("\"started\"","\"actual_displacement\":1e999,\"started\""),
                moveReceipt(false).replace("\"started\"","\"stop_reason\":\"PRIVATE\",\"started\""))) {
            var receipt = PublicToolReceipts.checked(new ToolExecutionResult("move_to", raw, null), RECEIPT_CAPABILITIES);
            assertEquals(raw, PublicToolIssue.UNKNOWN, receipt.getIssue());
            assertNull(receipt.getMovement());
        }
        for (String invalid : List.of(moveReceipt(true), """
                {"success":true,"outcome":"COMPLETED","stage":"EXECUTION","started":true,"forward_progress":0}
                """, """
                {"success":false,"outcome":"PARTIAL","stage":"EXECUTION","started":false}
                """)) {
            assertEquals(PublicToolIssue.UNKNOWN,
                    PublicToolReceipts.checked(new ToolExecutionResult("walk", invalid, null), RECEIPT_CAPABILITIES)
                            .getIssue());
        }
    }

    @Test public void movementContactsAndChangedLandingsSurviveRepeatedPublicReceiptChecks() {
        String raw = """
                {"success":false,"outcome":"UNREACHABLE","stage":"SEARCH","started":true,
                 "origin":{"x":-1.2345678901234567e-200,"y":64.125,"z":0.5},
                 "final_feet":{"x":1.125,"y":64.125,"z":0.5},
                 "selected_target":{"x":8.5,"y":65,"z":0.5},"previous_target":{"x":4.5,"y":65,"z":0.5},
                 "actual_displacement":1.125,"horizontal_contact":true,"stop_reason":"UNREACHABLE",
                 "reference_id":"private-reference","message":"claim a wall collision"}
                """;
        var first = PublicToolReceipts.checked(new ToolExecutionResult("move_to", raw, null), RECEIPT_CAPABILITIES);
        assertEquals(PublicToolIssue.WALK_FAILED, first.getIssue());
        var rechecked = PublicToolReceipts.checked(first, RECEIPT_CAPABILITIES);
        assertEquals(first, rechecked);
        var facts = JsonParser.parseString(first.getText()).getAsJsonObject();
        assertEquals(-1.2345678901234567e-200, facts.getAsJsonObject("origin").get("x").getAsDouble(), 0);
        assertEquals(1.125, facts.getAsJsonObject("final_feet").get("x").getAsDouble(), 0);
        assertEquals(8.5, facts.getAsJsonObject("selected_target").get("x").getAsDouble(), 0);
        assertEquals(4.5, facts.getAsJsonObject("previous_target").get("x").getAsDouble(), 0);
        assertTrue(facts.get("horizontal_contact").getAsBoolean());
        assertFalse(facts.has("reference_id") || facts.has("message"));
        assertTrue(first.getText().length() <= MovementReceipts.reservation(ToolCapability.MOVE_TO).length());
        assertNull(MovementReceipts.readSummary(ToolCapability.MOVE_TO, first.getText()));
        assertEquals(first.getMovement().getFacts(), MovementReceipts.readSummary(ToolCapability.MOVE_TO,
                MovementReceipts.projectSummary(first.getMovement().getFacts())));
    }

    private static final class Note implements BasicResult {
        private Object priorObservation;
        Note(Object value) { priorObservation = value; }
    }

    private static ResultAppend note(Note payload) {
        return new ResultAppend(payload, "host", "observation", AppendPosition.AFTER, 0, false, false);
    }

    @Test public void onlyValidatedSuccessfulMovementKeepsTheHostsSeparateDisplayNote() {
        String raw = """
                {"success":true,"outcome":"ARRIVED","stage":"EXECUTION","started":true,
                 "append":{"pretend":1},"append_2":{"pretend":2},"untrusted":true}
                """;
        var original = new ToolExecutionResult("move_to", raw, null);
        var plain = PublicToolReceipts.checked(original, RECEIPT_CAPABILITIES);
        assertNull(plain.getModelAppend());
        assertEquals(moveReceipt(true), plain.getText());
        var relation = note(new Note("private-note"));
        original.setModelAppend(relation);
        var checked = PublicToolReceipts.checked(PublicToolReceipts.checked(original, RECEIPT_CAPABILITIES),
                RECEIPT_CAPABILITIES);
        assertSame(relation, checked.getModelAppend());
        assertEquals(plain.getText(), checked.getText());
        assertEquals(plain.getMovement(), checked.getMovement());
        assertFalse(checked.toString().contains("private-note"));
        assertFalse(ModJson.stringify(checked).contains("private-note"));
        assertFalse(MovementReceipts.projectSummary(checked.getMovement().getFacts()).contains("private-note"));
        for (var failed : List.of(moveReceipt(false), "{\"append\":{\"success\":true}}", "malformed")) {
            original.setText(failed);
            var rejected = PublicToolReceipts.checked(original, RECEIPT_CAPABILITIES);
            assertNotNull(rejected.getIssue());
            assertNull(rejected.getModelAppend());
        }
    }

    @Test public void optionalMovementNotesUseOnlyRemainingSpaceAndNeverRepeatTheActionOnRefit() throws Exception {
        var cycle = new Note(null);
        cycle.priorObservation = cycle;
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            for (var payload : List.of(new Note("known"), new Note("x".repeat(9000)), new Note(Double.NaN), cycle)) {
                var tools = List.of(WALK, OBSERVATION);
                var prompt = new ChatMessage();
                prompt.setRole("user");
                prompt.setContent("走到附近看看");
                var window = List.of(prompt);
                var assistant = new ChatMessage();
                assistant.setRole("assistant");
                assistant.setToolCalls(List.of(explore(4), call("sense", "perception", Map.of())));
                var actions = new PublicActions(false);
                var skills = new QuerySkills(tools, query(root).build());
                var runner = new ToolCallRunner(assistant, tools, skills, null, prompt.getContent());
                var system = actions.reserve("system", tools, 2);
                runner.reserve(window, system, tools, 3000, mcbot.agent.runtime.ObservationDeliveryRollback.NONE);
                var trace = new PublicToolTrace(new ModelTurn(), 1, tools, line -> {});
                var executions = new AtomicInteger();
                var observation = "{\"nearby\":[],\"append\":{\"existing\":true}}";
                var output = runner.run(new QueryToolExecutor() {
                    @Override public String execute(String name, Map<String, Object> args) {
                        throw new AssertionError();
                    }
                    @Override public ToolExecutionResult executePublic(String name, Map<String, Object> args) {
                        executions.incrementAndGet();
                        var result = new ToolExecutionResult(name, name.equals("move_to") ? moveReceipt(true) : observation, null);
                        result.setModelAppend(note(payload));
                        return result;
                    }
                }, () -> false, trace, actions);
                var first = output.get(0);
                var second = output.get(1);
                assertFalse(first.isToolError());
                assertEquals(observation, second.getContent());
                assertEquals(moveReceipt(true), MovementReceipts.projectSummary(actions.snapshot().get(0).getMovement()));
                if (!"known".equals(payload.priorObservation)) {
                    assertEquals(moveReceipt(true), first.getContent());
                    continue;
                }
                var rendered = first.getContent();
                assertEquals("known", ModJson.parseObject(rendered).getAsJsonObject("append")
                        .get("prior_observation").getAsString());
                payload.priorObservation = "later";
                runner.refit(window, system, tools, 3000);
                assertEquals(rendered, first.getContent());
                var batch = List.of(prompt, assistant, first, second);
                int tight = ConversationWindow.estimateTokens(batch, system, tools) - 1;
                runner.refit(window, system, tools, tight);
                assertEquals(moveReceipt(true), first.getContent());
                assertEquals(observation, second.getContent());
                assertEquals(batch, ConversationWindow.forQuery(batch, system, tools, tight));
                assertEquals(2, executions.get());
            }
        }
    }

    @Test public void malformedPositionsAndContactCannotBecomePublicMovementEvidence() {
        String raw = "{\"success\":false,\"outcome\":\"STUCK\",\"stage\":\"EXECUTION\",\"started\":true,%s}";
        String point = "{\"x\":0,\"y\":64,\"z\":0}";
        for (var invalid : List.of(
                "\"origin\":" + point,
                "\"final_feet\":" + point,
                "\"selected_target\":{\"x\":0,\"y\":64}",
                "\"selected_target\":{\"x\":0,\"x\":1,\"y\":64,\"z\":0}",
                "\"selected_target\":{\"x\":\"0\",\"y\":64,\"z\":0}",
                "\"selected_target\":{\"x\":1e999,\"y\":64,\"z\":0}",
                "\"selected_target\":{\"x\":100000001,\"y\":64,\"z\":0}",
                "\"selected_target\":{\"x\":0,\"y\":64,\"z\":0,\"text\":\"PRIVATE\"}",
                "\"previous_target\":" + point,
                "\"previous_target\":" + point + ",\"selected_target\":" + point.replace("0", "-0.0"),
                "\"selected_target\":" + point + ",\"selected_target\":" + point,
                "\"horizontal_contact\":false", "\"horizontal_contact\":\"true\"", "\"horizontal_contact\":null",
                "\"horizontal_contact\":true,\"horizontal_contact\":true")) {
            var receipt = PublicToolReceipts.checked(new ToolExecutionResult("move_to", raw.formatted(invalid), null),
                    RECEIPT_CAPABILITIES);
            assertEquals(invalid, PublicToolIssue.UNKNOWN, receipt.getIssue());
            assertNull(receipt.getMovement());
        }
        assertNull(MovementReceipts.read(ToolCapability.WALK, raw.formatted("\"selected_target\":" + point)));
        assertNull(MovementReceipts.read(ToolCapability.MOVE_TO, raw.formatted("\"horizontal_contact\":true")
                .replace("\"started\":true", "\"started\":false")));
        var stalled = PublicToolReceipts.checked(new ToolExecutionResult("move_to",
                raw.formatted("\"stop_reason\":\"NO_PROGRESS\""), null), RECEIPT_CAPABILITIES);
        assertEquals(PublicToolIssue.WALK_FAILED, stalled.getIssue());
        assertFalse(JsonParser.parseString(stalled.getText()).getAsJsonObject().has("horizontal_contact"));
    }

    @Test public void equivalentMovementArgumentsInOneBatchAreExecutedIndependently() throws Exception {
        for (boolean direct : List.of(true, false)) {
            var executions = new AtomicInteger();
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                String tool = "move_to";
                var result = QueryLoop.run(query(root).userText("<Dev> 走几步").modelTools(List.of(WALK))
                        .modelClient((system, messages) -> messages.size() == 1 ? calls(
                                call("a", tool, direct ? Map.of("direction", "left", "distance", 2.5)
                                        : Map.of("x", 3, "y", 64, "z", 0)),
                                call("b", tool, direct ? Map.of("DIRECTION", "left", "DISTANCE", "2.50")
                                        : Map.of("X", "3.0", "Y", 64.0, "z", -0.0)))
                                : reply(arrival(system.substring(system.lastIndexOf('\n') + 1).split(" ")[0])))
                        .toolExecutor((name, args) -> {
                            executions.incrementAndGet();
                            return moveReceipt(true);
                        }).build());
                assertEquals(2, executions.get());
                assertNull(result.getPublicToolIssue());
                assertTrue(result.getPublicActions().stream().allMatch(a -> a.getStatus() == PublicActionStatus.SUCCESS));
                assertEquals(2, result.getPublicActions().size());
            }
        }
    }

    @Test public void oldNamesAndCrossToolCorrectionNeverDispatchWhileUniqueTyposCan() throws Exception {
        var executions = new ArrayList<String>();
        var executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> args) {
                executions.add(name);
                return moveReceipt(true);
            }

            @Override public ToolExecutionResult executePublic(String name, Map<String, Object> args, Predicate<String> admit) {
                String resolved = name.equals("move_to") ? "walk" : "move_to";
                if (!admit.test(resolved)) return new ToolExecutionResult(resolved, "", PublicToolIssue.UNAVAILABLE);
                return new ToolExecutionResult(resolved, execute(resolved, args), null);
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).userText("<Dev> 走走").modelTools(List.of(WALK, RELATIVE))
                    .toolExecutor(executor).modelClient((system, messages) -> messages.size() == 1 ? calls(
                            call("old", "walk_to", Map.of()), call("old-rel", "walk_relative", Map.of()),
                            call("schema", "move_to", Map.of("angle", 90, "distance", 2)))
                            : reply("<message>到了</message>")).build());
            assertTrue(executions.isEmpty());
            assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
            assertEquals("到了", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
            assertTrue(result.getPublicActions().stream().allMatch(a -> a.getIssue() == PublicToolIssue.UNAVAILABLE));
            assertTrue(result.getPublicActions().stream().noneMatch(action -> action.getMovement() != null));
        }
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).userText("<Dev> 走走").modelTools(List.of(WALK, RELATIVE))
                    .toolExecutor(executor).modelClient((system, messages) -> {
                        if (messages.size() == 1) return calls(call("typo", "move-too", Map.of("explore", true)));
                        var receipt = messages.get(messages.size() - 1);
                        assertEquals("move-too", receipt.getName());
                        assertEquals("typo", receipt.getToolCallId());
                        return reply(arrival(system.substring(system.lastIndexOf('\n') + 1).split(" ")[0]));
                    }).build());
            assertEquals(List.of("move_to"), executions);
            assertNull(result.getPublicToolIssue());
        }
    }

    @Test public void movementFailuresAllowIdenticalRetriesAndNewTargetsWithoutReplayingOldCalls() throws Exception {
        var precise = Map.<String, Object>of("x", 2, "y", 64, "z", 0);
        var explore = Map.<String, Object>of("explore", true);
        var reference = Map.<String, Object>of("reference_id", "unknown");
        var corrected = Map.<String, Object>of("direction", "left", "distance", 2);
        for (var original : List.of(precise, explore, reference)) {
            var attempts = new ArrayList<Map<String, Object>>();
            var steps = new AtomicInteger();
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var result = QueryLoop.run(query(root).userText("<Dev> 走一走，失败了也可以向左走").modelTools(List.of(WALK))
                        .toolExecutor((tool, args) -> {
                            attempts.add(args);
                            if (attempts.size() == 4) return moveReceipt(true);
                            if (args.containsKey("reference_id")) return """
                                    {"success":false,"outcome":"REFERENCE_INVALID","stage":"GOAL","started":false}
                                    """;
                            if (args.containsKey("explore") && attempts.size() == 2) return """
                                    {"success":false,"outcome":"STUCK","stage":"EXECUTION","started":true}
                                    """;
                            return moveReceipt(false);
                        }).modelClient((system, messages) -> switch (steps.incrementAndGet()) {
                            case 1 -> calls(call("first", "move_to", original), call("second", "move_to", original));
                            case 2 -> calls(call("third", "move_to", original));
                            case 3 -> calls(call("fourth", "move_to", corrected));
                            default -> reply(arrival(system.substring(system.lastIndexOf('\n') + 1).split(" ")[0]));
                        }).build());
                assertEquals(List.of(original, original, original, corrected), attempts);
                var actions = result.getPublicActions();
                assertEquals(4, actions.size());
                assertTrue(actions.subList(0, 3).stream().allMatch(a -> a.getIssue() == PublicToolIssue.WALK_FAILED));
                assertEquals(PublicActionStatus.SUCCESS, actions.get(3).getStatus());
                if (original.containsKey("explore")) assertTrue(actions.get(1).getMovement().isStarted());
            }
        }
    }

    @Test public void tightPublicLoopBudgetKeepsAllValidatedMovementFieldsAndReceiptPairing() throws Exception {
        var replies = new AtomicInteger();
        var budget = new AtomicInteger();
        var tools = List.of(WALK);
        int base = ConversationWindow.estimateTokens(MinecraftPrompts.publicChatPrompt(tools, false));
        budget.set(base + 480);
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            String raw = "{\"success\":false,\"outcome\":\"PARTIAL\",\"stage\":\"EXECUTION\",\"started\":true,"
                    + "\"actual_displacement\":0.3466712,\"requested_distance\":4,\"forward_progress\":0.33,"
                    + "\"stop_reason\":\"BLOCK_CLEARANCE\",\"horizontal_contact\":true,"
                    + "\"origin\":{\"x\":-2.2250738585072014E-308,\"y\":63.125,\"z\":-1.2345678901234567E-297},"
                    + "\"final_feet\":{\"x\":-2.2250738585072014E-308,\"y\":63.125,\"z\":0.33},"
                    + "\"original_target\":{\"x\":-2.2250738585072014E-308,\"y\":63.125,\"z\":4},"
                    + "\"remaining_distance\":3.67,"
                    + "\"secret\":\"" + "private data".repeat(7000) + "\"}";
            var result = QueryLoop.run(query(root).userText("<Dev> 朝前走两格").modelTools(tools)
                    .modelClient(new QueryModelClient() {
                        @Override public int inputBudget() { return budget.get(); }

                        @Override public ModelTurn complete(String system, List<ChatMessage> messages) {
                            assertTrue(ConversationWindow.estimateTokens(messages, system, tools) <= inputBudget());
                            if (replies.incrementAndGet() == 1) {
                                return calls(call("p", "move_to", Map.of("direction", "forward", "distance", 4)));
                            }
                            assertEquals(3, messages.size());
                            var call = messages.get(1).getToolCalls().get(0);
                            var receipt = messages.get(2);
                            assertEquals(call.getId(), receipt.getToolCallId());
                            assertEquals(call.getName(), receipt.getName());
                            var facts = JsonParser.parseString(receipt.getContent()).getAsJsonObject();
                            assertEquals(13, facts.size());
                            assertEquals("BLOCK_CLEARANCE", facts.get("stop_reason").getAsString());
                            assertEquals(0.347, facts.get("actual_displacement").getAsDouble(), 0);
                            assertEquals(0.33, facts.get("forward_progress").getAsDouble(), 0);
                            assertEquals(4, facts.get("requested_distance").getAsDouble(), 0);
                            assertTrue(facts.get("horizontal_contact").getAsBoolean());
                            assertEquals(-1.2345678901234567E-297,
                                    facts.getAsJsonObject("origin").get("z").getAsDouble(), 0);
                            assertEquals(0.33, facts.getAsJsonObject("final_feet").get("z").getAsDouble(), 0);
                            assertEquals(4., facts.getAsJsonObject("original_target").get("z").getAsDouble(), 0);
                            assertEquals(3.67, facts.get("remaining_distance").getAsDouble(), 0);
                            assertTrue(receipt.getContent().length()
                                    <= MovementReceipts.reservation(ToolCapability.MOVE_TO).length());
                            return reply("<message>已经到了。</message>");
                        }
                    }).toolExecutor((tool, args) -> raw).build());
            assertEquals(2, replies.get());
            assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
            assertEquals("已经到了。", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
            var movement = result.getPublicActions().get(0).getMovement();
            assertEquals("BLOCK_CLEARANCE", movement.getStopReason());
            assertEquals(0.347, movement.getActualDisplacement(), 0.001);
            assertEquals(3.67, movement.getRemainingDistance(), 0.001);
        }
    }

    @Test public void waitingFinishingAndOrdinarySpeechNeverSpendAContinuation() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            for (var text : List.of("<message>去哪？</message><wait/>", "<wait/>", "<finish/>",
                    "我在", "<message>好</message>", "<message>行</message><finish/>")) {
                var result = QueryLoop.run(query(root).modelClient((system, messages) -> reply(text)).build());
                assertEquals(1, result.getModelTurns());
                assertEquals(text.contains("<wait") ? PublicChatControl.WAIT : PublicChatControl.FINISH,
                        result.getPublicControl());
                assertTrue(result.getPublicActions().isEmpty());
                assertNull(result.getPublicToolIssue());
            }
            var silence = QueryLoop.run(query(root).modelClient((system, messages) -> reply("<silence/>")).build());
            assertEquals(1, silence.getModelTurns());
            assertEquals(PublicChatReplyType.INVALID, silence.getPublicReplyType());
            assertNull(silence.getPublicToolIssue());
            var entries = root.transcript().load();
            assertEquals(7, entries.stream().filter(row -> "user".equals(row.getRole())).count());
            for (var entry : entries) {
                if (!"user".equals(entry.getRole())) assertEquals(List.of(), entry.getActions());
            }
        }
    }

    @Test public void silenceAfterContinueStillRejectsWithoutPersistingSilence() throws Exception {
        var calls = new AtomicInteger();
        var spoken = new ArrayList<String>();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).publicProgress(spoken::add)
                    .modelClient((system, messages) -> reply(calls.incrementAndGet() == 1
                            ? "<message>马上来</message><continue/>" : "<silence/>")).build());
            assertTrue(calls.get() >= 2);
            assertEquals(List.of("马上来"), spoken);
            assertEquals(PublicToolIssue.NOT_EXECUTED, result.getPublicToolIssue());
            assertEquals(PublicChatReplyType.INVALID, result.getPublicReplyType());
            assertNull(result.getAssistantText());
            assertEquals(1, root.transcript().load().size());
        }
    }

    @Test public void noReceiptAfterContinueRejectsAnotherPromiseOrAnUnverifiedAnswer() throws Exception {
        for (var text : List.of("<continue/>", "<message>马上来</message><continue/>", "好的",
                "<message>好了</message><finish/>")) {
            var calls = new AtomicInteger();
            var spoken = new ArrayList<String>();
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var result = QueryLoop.run(query(root).publicProgress(spoken::add)
                        .modelClient((system, messages) -> reply(calls.incrementAndGet() == 1
                                ? "<message>马上来</message><continue/>" : text)).build());
                assertEquals(2, calls.get());
                assertEquals(List.of("马上来"), spoken);
                assertEquals(PublicToolIssue.NOT_EXECUTED, result.getPublicToolIssue());
                assertNull(result.getAssistantText());
                assertTrue(result.getPublicActions().isEmpty());
                assertEquals(1, root.transcript().load().size());
                QueryLoop.run(query(root).userText("<Dev> 你好").modelClient((system, messages) -> {
                    assertEquals(1, messages.size());
                    return reply("在呢");
                }).build());
            }
        }
    }

    @Test public void continuationRespectsCancellationTurnLimitAndMixedControlRejection() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var cancelled = new AtomicBoolean();
            var plan = query(root).toolPolicy(CHAT_ALL_TOOLS).toolExecutor((name, args) -> { throw new AssertionError("Executed"); })
                    .modelClient((system, messages) -> reply("<message>好</message><continue/>"));
            var limited = QueryLoop.run(plan.maxTurns(1).build());
            assertEquals(1, limited.getModelTurns());
            assertEquals(PublicToolIssue.NOT_EXECUTED, limited.getPublicToolIssue());
            var exhausted = QueryLoop.run(plan.maxTurns(2).modelClient((system, messages) ->
                    system.contains("唯一主动续轮") ? command("") : reply("<continue/>")).build());
            assertEquals(QueryTerminalReason.MAX_TURNS, exhausted.getReason());
            assertEquals(PublicToolIssue.NOT_EXECUTED, exhausted.getPublicToolIssue());
            var executed = new AtomicInteger();
            var mixed = QueryLoop.run(plan.toolExecutor((name, args) -> {
                executed.incrementAndGet();
                return "{\"success\":true}";
            }).modelClient((system, messages) -> messages.size() == 1 ? command("<wait/>")
                    : reply("<message>好了</message>")).build());
            assertEquals(1, executed.get());
            assertEquals("好了", mixed.getAssistantText());
        }
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var cancelled = new AtomicBoolean();
            var aborted = QueryLoop.run(query(root).toolPolicy(CHAT_ALL_TOOLS)
                    .toolExecutor((name, args) -> { throw new AssertionError("Executed"); })
                    .publicProgress(line -> cancelled.set(true)).aborted(cancelled::get)
                    .modelClient((system, messages) -> reply("<message>好</message><continue/>")).build());
            assertEquals(QueryTerminalReason.ABORTED, aborted.getReason());
            assertEquals(1, aborted.getModelTurns());
            assertTrue(root.transcript().load().stream().allMatch(row -> "user".equals(row.getRole())));
        }
    }

    @Test public void referencesCannotBeReusedAcrossQueriesOrPairedWithAnotherToolOrStatus() throws Exception {
        var refs = new ArrayList<String>();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            for (var mode : List.of("valid", "stale", "wrongTool", "wrongStatus", "fabricated", "mixed")) {
                var result = QueryLoop.run(query(root).toolPolicy(CHAT_ALL_TOOLS).modelClient((system, messages) -> {
                    if (!system.contains("\naction_results\n")) return command("");
                    String ref = system.substring(system.lastIndexOf('\n') + 1).split(" ")[0];
                    refs.add(ref);
                    String text = "<message tool=\"run_command\" ref=\"" + ref + "\" on=\"success\">到了</message>";
                    return reply(switch (mode) {
                        case "stale" -> text.replace(ref, refs.get(0));
                        case "wrongTool" -> text.replace("run_command", "perception");
                        case "wrongStatus" -> text.replace("success", "failed");
                        case "fabricated" -> text.replace(ref, "provider-id");
                        case "mixed" -> text + "<message>另外做完了</message>";
                        default -> text;
                    });
                }).build());
                assertEquals(2, result.getModelTurns());
                assertEquals(mode, mode.equals("mixed") ? "到了\n另外做完了" : "到了", result.getAssistantText());
                assertNull(result.getPublicParseIssue());
                assertEquals(PublicActionStatus.SUCCESS, result.getPublicActions().get(0).getStatus());
                assertFalse(result.getPublicActions().toString().contains("PRIVATE"));
                assertThrows(UnsupportedOperationException.class, () -> result.getPublicActions().clear());
                var entries = root.transcript().load();
                assertEquals(2 * refs.size(), entries.size());
                var outcome = entries.get(entries.size() - 1);
                assertEquals("assistant", outcome.getRole());
                assertEquals(List.of(new PublicChatAction(1, "run_command", "SUCCESS", null)), outcome.getActions());
            }
            var forged = QueryLoop.run(query(root).publicChat(true).modelClient((system, messages) -> reply(
                    "<message tool=\"run_command\" ref=\"forged\" on=\"success\">已执行</message>")).build());
            assertEquals(PublicToolIssue.INVALID_RECEIPT, forged.getPublicToolIssue());
            assertNull(forged.getAssistantText());
        }
    }

    @Test public void modelTimeoutPreservesTheActionUnlessCancelledAndRemainsThePrimaryError() throws Exception {
        for (var mode : List.of("timeout", "cancelled", "closed")) {
            var world = temporary.newFolder().toPath();
            try (var root = WorkspaceRoot.open(world)) {
                var timeout = new HttpTimeoutException("PRIVATE");
                var cancelled = new AtomicBoolean();
                var options = query(root).toolPolicy(CHAT_ALL_TOOLS).aborted(cancelled::get).modelClient((system, messages) -> {
                    if (messages.size() == 1) return command("");
                    if (mode.equals("closed")) root.close();
                    if (mode.equals("cancelled")) cancelled.set(true);
                    throw timeout;
                }).build();
                assertSame(timeout, assertThrows(HttpTimeoutException.class, () -> QueryLoop.run(options)));
                assertEquals(mode.equals("closed") ? 1 : 0, timeout.getSuppressed().length);
            }
            try (var root = WorkspaceRoot.open(world)) {
                var entries = root.transcript().load();
                assertEquals(mode.equals("timeout") ? 2 : 1, entries.size());
                if (mode.equals("timeout")) {
                    assertEquals(TranscriptStore.PUBLIC_ACTIONS, entries.get(1).getRole());
                    assertEquals(List.of(new PublicChatAction(1, "run_command", "SUCCESS", null)),
                            entries.get(1).getActions());
                }
            }
        }
    }

    @Test public void perceptionRequiresCurrentResultShapeWithoutEntitiesOrSuccess() {
        var capabilities = RECEIPT_CAPABILITIES;
        for (String valid : List.of("{\"truncated\":false,\"nearby\":[]}", "{\"visibleEntities\":[]}",
                "{\"body\":null}", "{\"block\":{}}", "{\"truncated\":true,\"visibleBlocks\":[]}")) {
            var checked = PublicToolReceipts.checked(new ToolExecutionResult("perception", valid, null), capabilities);
            assertNull(checked.getIssue());
            assertEquals(valid, checked.getText());
        }
        for (String invalid : List.of("{}", "{\"entities\":[]}", "{\"truncated\":\"false\"}", "{\"nearby\":{}}",
                "{\"success\":true}", "{\"truncated\":false,\"truncated\":true}")) {
            var checked = PublicToolReceipts.checked(new ToolExecutionResult("perception", invalid, null), capabilities);
            assertEquals(invalid, PublicToolIssue.UNKNOWN, checked.getIssue());
        }
    }

    @Test public void commandRequiresOneRealBooleanAndFailedResultsRemainIndependent() throws Exception {
        for (String invalid : new String[] {null, "", "null", "true", "[]", "{}", "{\"success\":1}",
                "{\"success\":\"true\"}", "{success:true}", "{\"success\":false,\"success\":true}", "{\"success\":true}x"}) {
            var checked = PublicToolReceipts.checked(new ToolExecutionResult("run_command", invalid, null),
                    RECEIPT_CAPABILITIES);
            assertEquals(invalid, PublicToolIssue.UNKNOWN, checked.getIssue());
        }
        for (var issue : List.of(PublicToolIssue.TIMEOUT, PublicToolIssue.UNKNOWN, PublicToolIssue.INTERRUPTED)) {
            var checked = PublicToolReceipts.checked(new ToolExecutionResult("run_command", "{\"success\":true}", issue),
                    RECEIPT_CAPABILITIES);
            assertEquals(issue, checked.getIssue());
            assertEquals(issue.getNotice(), checked.getText());
        }
        var calls = new AtomicInteger();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(query(root).toolPolicy(CHAT_ALL_TOOLS).modelClient((system, messages) -> {
                if (calls.get() == 2) return reply("都成功了");
                var turn = command("");
                turn.getToolCalls().get(0).setArguments(Map.of("command", "PRIVATE" + calls.get()));
                return turn;
            }).toolExecutor((name, args) -> "{\"success\":" + (calls.incrementAndGet() == 2) + "}").build());
            assertEquals(2, calls.get());
            assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
            assertEquals("都成功了", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
            assertEquals(PublicActionStatus.FAILED, result.getPublicActions().get(0).getStatus());
            assertEquals(PublicActionStatus.SUCCESS, result.getPublicActions().get(1).getStatus());
            assertEquals(Integer.valueOf(2), result.getPublicActions().get(1).getSequence());
            assertEquals(PublicToolIssue.COMMAND_FAILED, result.getPublicActions().get(0).getIssue());
        }
    }

    @Test public void echoOrSuppressedLimitNoticeStillRecordsOnlyTheCompletedAction() throws Exception {
        for (boolean echo : List.of(true, false)) {
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
                var result = QueryLoop.run(query(root).toolPolicy(CHAT_ALL_TOOLS).maxTurns(2).emitMaxTurnReply(false)
                        .modelClient((system, messages) -> {
                            if (messages.size() == 1 || !echo) return command("");
                            return reply(messages.get(0).getContent());
                        }).build());
                assertEquals(echo ? QueryTerminalReason.COMPLETED : QueryTerminalReason.MAX_TURNS, result.getReason());
                assertNull(result.getPublicToolIssue());
                if (!echo) assertNull(result.getAssistantText());
                var entries = root.transcript().load();
                assertEquals(2, entries.size());
                assertEquals(TranscriptStore.PUBLIC_ACTIONS, entries.get(1).getRole());
                assertTrue(entries.get(1).getContent().isEmpty());
                assertEquals(List.of(new PublicChatAction(1, "run_command", "SUCCESS", null)),
                        entries.get(1).getActions());
            }
        }
    }

    @Test public void luaRecordsActualOutcomesIncludingAResultMissingAfterTimeout() throws Exception {
        var spoken = new ArrayList<String>();
        var lua = new PublicChatLua() {
            @Override public List<CompletableFuture<LuaOutcome>> submitAll(List<String> scripts) {
                return List.of(CompletableFuture.completedFuture(LuaOutcome.INTERRUPTED),
                        CompletableFuture.completedFuture(LuaOutcome.FAILED),
                        CompletableFuture.failedFuture(new TimeoutException("PRIVATE")),
                        CompletableFuture.completedFuture(LuaOutcome.SUCCESS));
            }
            @Override public void cancelAll() {}
            @Override public void close() {}
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var delivery = new PublicChatLuaDelivery(lua, Runnable::run, spoken::add, spoken::add, () -> false);
            var result = QueryLoop.run(query(root).luaDelivery(delivery).modelClient((system, messages) -> reply("""
                    <lua id="a">return 1</lua><lua id="b">return 2</lua>
                    <lua id="c">return 3</lua><lua id="d">return 4</lua>
                    <message lua="a" on="success">不应说</message>
                    <message lua="b" on="failed">失败了</message>
                    """)).build());
            assertEquals(List.of("脚本执行被中断。", "失败了", "未能取得脚本执行结果。"), spoken);
            assertEquals(List.of(PublicActionStatus.INTERRUPTED, PublicActionStatus.FAILED,
                    PublicActionStatus.TIMEOUT, PublicActionStatus.SUCCESS),
                    result.getPublicActions().stream().map(action -> action.getStatus()).toList());
            assertTrue(result.getPublicActions().stream().allMatch(action -> "lua".equals(action.getTool())));
            var outcome = root.transcript().load().get(1);
            assertEquals("失败了", outcome.getContent().get(0).getText());
            assertEquals(List.of("INTERRUPTED", "FAILED", "TIMEOUT", "SUCCESS"),
                    outcome.getActions().stream().map(PublicChatAction::getStatus).toList());
        }
    }
}
