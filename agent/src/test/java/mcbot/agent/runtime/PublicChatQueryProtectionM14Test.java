package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.session.domain.PublicChatFrame;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** M1.4 — PublicChatQuery lifecycle regressions for context protection. */
public class PublicChatQueryProtectionM14Test extends AgentTest {
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void thirdQueryWindowStillProtectsFirstToolBatchUnderTightBudget() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            TranscriptStore transcript = root.transcript();
            var session = new PublicChatSession(transcript);
            var protection = session.protection();
            var options = QueryOptions.builder()
                    .transcript(transcript)
                    .publicChat(true)
                    .publicSession(session)
                    .userText("<Dev> start")
                    .modelClient(stubModel())
                    .build();
            var query = new PublicChatQuery(options, () -> false);

            var conversation = new ArrayList<ChatMessage>();
            conversation.add(PublicChatProjection.preview("<Dev> batch1", ""));
            ToolCall call1 = toolCall("wire-a", "move_to");
            query.protectToolBatch(List.of(call1));
            String key1 = call1.getRuntimeInvocationId();
            conversation.addAll(toolRound(call1, "r1"));

            conversation.add(PublicChatProjection.preview("<Dev> " + "pad".repeat(50), ""));
            ToolCall call2 = toolCall("wire-b", "dig");
            query.protectToolBatch(List.of(call2));
            String key2 = call2.getRuntimeInvocationId();
            conversation.addAll(toolRound(call2, "r2-body"));

            conversation.add(PublicChatProjection.current(new PublicChatLine("player", null, "Dev", "now"), "", null));

            int essential = ConversationWindow.estimateTokens(
                    List.of(
                            conversation.get(0),
                            conversation.get(1),
                            conversation.get(2),
                            conversation.get(4),
                            conversation.get(5),
                            conversation.get(6)),
                    "",
                    List.of());
            int budget = essential + 4;

            query.queryWindow(conversation, "", List.of(), budget, 32_000);
            query.queryWindow(conversation, "", List.of(), budget, 32_000);
            var window = query.queryWindow(conversation, "", List.of(), budget, 32_000);

            assertEquals(Set.of(key1, key2), protection.queryWindowProtection().getToolInvocationIds());
            assertEquals(2, window.stream().filter(row -> "tool".equals(row.getRole())).count());
            assertTrue(window.stream().anyMatch(row -> toolBody(row, key1, "r1")));
        }
    }

    @Test
    public void missingMandatoryWorkEventRejectsInsteadOfSilentlyPassing() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var session = new PublicChatSession(root.transcript());
            session.protection()
                    .register(ProtectionLease.builder()
                            .leaseId("work")
                            .subset(ProtectionSubset.WORK)
                            .owner("task:1")
                            .reason(ProtectionReason.WORK_DEPENDENCY)
                            .eventIds(Set.of("work-p", "work-a"))
                            .sessionGeneration(session.protection().sessionGeneration())
                            .build());
            var options = QueryOptions.builder()
                    .transcript(root.transcript())
                    .publicChat(true)
                    .publicSession(session)
                    .userText("<Dev> now")
                    .modelClient(stubModel())
                    .build();
            var query = new PublicChatQuery(options, () -> false);
            ChatMessage current = PublicChatProjection.current(new PublicChatLine("c", null, "Dev", "x"), "", null);
            var conversation = new ArrayList<ChatMessage>();
            conversation.add(current);
            var window = List.of(current);
            assertThrows(
                    AgentException.class,
                    () -> query.guardModelRequest(window, conversation, "", List.of(), 32_000));
        }
    }

    @Test
    public void mandatoryEventRecoveredFromSessionTurnsBeforeSatisfactionCheck() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var session = new PublicChatSession(root.transcript());
            session.protection()
                    .register(ProtectionLease.builder()
                            .leaseId("work")
                            .subset(ProtectionSubset.WORK)
                            .owner("task:1")
                            .reason(ProtectionReason.WORK_DEPENDENCY)
                            .eventIds(Set.of("work-p"))
                            .sessionGeneration(session.protection().sessionGeneration())
                            .build());
            PublicChatTurn work = turn("work-p", "work-a", "dependency evidence");
            var frame = new PublicChatFrame(
                    new PublicChatLine("c", null, "Dev", "now"),
                    "",
                    List.of(work),
                    "",
                    0);
            injectTurns(session, List.of(work));
            var options = QueryOptions.builder()
                    .transcript(root.transcript())
                    .publicChat(true)
                    .publicSession(session)
                    .userText("<Dev> now")
                    .modelClient(stubModel())
                    .build();
            var query = new PublicChatQuery(options, () -> false);
            ChatMessage current = PublicChatProjection.current(frame.getCurrent(), frame.getSummary(), null);
            var conversation = new ArrayList<ChatMessage>();
            conversation.add(current);
            var window = new ArrayList<ChatMessage>();
            window.addAll(PublicChatProjection.history(work));
            window.add(current);
            int budget = ConversationWindow.estimateTokens(window, "", List.of()) + 8;
            query.guardModelRequest(window, conversation, "", List.of(), budget);
        }
    }

    private static QueryModelClient stubModel() {
        return new QueryModelClient() {
            @Override
            public int inputBudget() {
                return 32_000;
            }

            @Override
            public ModelTurn complete(String system, List<ChatMessage> messages) {
                throw new AssertionError("No model call in protection test");
            }
        };
    }

    private static ToolCall toolCall(String providerId, String name) {
        ToolCall call = new ToolCall();
        call.setId(providerId);
        call.setName(name);
        return call;
    }

    private static List<ChatMessage> toolRound(ToolCall call, String body) {
        ChatMessage assistant = new ChatMessage();
        assistant.setRole("assistant");
        assistant.setContent("go");
        assistant.setToolCalls(List.of(call));
        ChatMessage receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setToolCallId(call.getId());
        receipt.setRuntimeInvocationId(call.getRuntimeInvocationId());
        receipt.setName(call.getName());
        receipt.setContent(body);
        return List.of(assistant, receipt);
    }

    private static boolean toolBody(ChatMessage row, String runtimeKey, String body) {
        return row != null
                && "tool".equals(row.getRole())
                && runtimeKey.equals(row.getRuntimeInvocationId())
                && body.equals(row.getContent());
    }

    private static PublicChatTurn turn(String playerId, String assistantId, String text) {
        return new PublicChatTurn(
                new PublicChatLine(playerId, null, "A", text),
                new PublicChatLine(assistantId, null, null, "ack"),
                false,
                List.of(),
                false);
    }

    private static void injectTurns(PublicChatSession session, List<PublicChatTurn> turns) throws Exception {
        var field = PublicChatSession.class.getDeclaredField("turns");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<PublicChatTurn> live = (List<PublicChatTurn>) field.get(session);
        live.addAll(turns);
        var loaded = PublicChatSession.class.getDeclaredField("loaded");
        loaded.setAccessible(true);
        loaded.setBoolean(session, true);
    }
}