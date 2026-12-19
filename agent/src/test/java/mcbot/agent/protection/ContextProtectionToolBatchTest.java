package mcbot.agent.protection;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.QueryWindowProtection;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.protection.domain.ToolRuntimeRef;
import org.junit.Test;

public class ContextProtectionToolBatchTest extends AgentTest {
    @Test
    public void multiBatchToolRefsAccumulatePerQuery() {
        var protection = new ContextProtection();
        String queryId = UUID.randomUUID().toString();
        protection.protectOpenToolChain(
                queryId, Set.of("player"), List.of(new ToolRuntimeRef(queryId, "a")));
        protection.protectOpenToolChain(
                queryId, Set.of("player"), List.of(new ToolRuntimeRef(queryId, "b"), new ToolRuntimeRef(queryId, "c")));
        var ids = protection.aggregateToolRuntimeRefs().stream()
                .map(ToolRuntimeRef::getInvocationId)
                .collect(Collectors.toSet());
        assertEquals(Set.of("a", "b", "c"), ids);
        var hint = protection.queryWindowProtection();
        assertEquals(Set.of("a", "b", "c"), hint.getToolInvocationIds());
        protection.releaseToolQuery(queryId);
        assertTrue(protection.aggregateToolRuntimeRefs().isEmpty());
    }

    @Test
    public void bothToolBatchesProtectedWhenBudgetTight() {
        var messages = new ArrayList<ChatMessage>();
        messages.add(PublicChatProjection.preview("<Dev> start", ""));
        messages.addAll(toolRound("call-a", "move", "result-a"));
        messages.add(PublicChatProjection.preview("<Dev> " + "noise".repeat(80), ""));
        messages.addAll(toolRound("call-b", "dig", "result-b-longer-body"));
        messages.add(PublicChatProjection.current(
                new PublicChatLine("player", null, "Dev", "now"), "", null));

        var hint = new QueryWindowProtection();
        hint.setToolInvocationIds(Set.of("call-a", "call-b"));
        int essential = ConversationWindow.estimateTokens(
                List.of(
                        messages.get(0),
                        messages.get(1),
                        messages.get(2),
                        messages.get(4),
                        messages.get(5),
                        messages.get(6)),
                "",
                List.of());
        int budget = essential + 4;
        assertTrue(ConversationWindow.estimateTokens(messages, "", List.of()) > budget);
        var window = ConversationWindow.forQuery(messages, "", List.of(), budget, 32_000, hint);
        long toolRows = window.stream().filter(row -> row != null && "tool".equals(row.getRole())).count();
        assertEquals(2, toolRows);
    }

    @Test
    public void tightBudgetOverflowsInsteadOfDroppingProtectedBatch() {
        var messages = new ArrayList<ChatMessage>();
        messages.addAll(PublicChatProjection.history(turn("work-p", "work-a", "critical dependency")));
        messages.addAll(PublicChatProjection.history(fillerTurn("f1-p", "f1-a")));
        messages.addAll(PublicChatProjection.history(fillerTurn("f2-p", "f2-a")));
        messages.add(PublicChatProjection.current(
                new PublicChatLine("current-p", null, "Dev", "now"), "", null));

        var hint = new QueryWindowProtection();
        hint.setEventIds(Set.of("work-p", "work-a"));
        int protectedAndCurrent = ConversationWindow.estimateTokens(
                List.of(messages.get(0), messages.get(1), messages.get(messages.size() - 1)), "", List.of());
        int budget = protectedAndCurrent + 5;
        assertTrue(ConversationWindow.estimateTokens(messages, "", List.of()) > budget);
        var selected = ConversationWindow.forQuery(messages, "", List.of(), budget, 32_000, hint);
        assertTrue(selected.stream().anyMatch(row -> wire(row, "work-p")));
        assertTrue(selected.stream().anyMatch(row -> wire(row, "current-p")));
        assertFalse(selected.stream().anyMatch(row -> wire(row, "f1-p")));
    }

    @Test
    public void impossibleProtectedBudgetRaisesOverflow() {
        ChatMessage work = PublicChatProjection.history(turn("p", "a", longText(400))).get(0);
        var hint = new QueryWindowProtection();
        hint.setEventIds(Set.of("p", "a"));
        int tiny = 40;
        assertThrows(AgentException.class, () -> ConversationWindow.forQuery(
                List.of(work, PublicChatProjection.current(
                        new PublicChatLine("c", null, "Dev", "x"), "", null)),
                "system", List.of(), tiny, 32_000, hint));
    }

    private static List<ChatMessage> toolRound(String callId, String tool, String body) {
        ChatMessage assistant = new ChatMessage();
        assistant.setRole("assistant");
        assistant.setContent("go");
        ToolCall call = new ToolCall();
        call.setId(callId);
        call.setName(tool);
        assistant.setToolCalls(List.of(call));
        ChatMessage receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setToolCallId(callId);
        receipt.setName(tool);
        receipt.setContent(body);
        return List.of(assistant, receipt);
    }

    private static PublicChatTurn turn(String playerId, String assistantId, String text) {
        return new PublicChatTurn(
                new PublicChatLine(playerId, null, "A", text),
                new PublicChatLine(assistantId, null, null, "ack"),
                false,
                List.of(),
                false);
    }

    private static PublicChatTurn fillerTurn(String playerId, String assistantId) {
        return turn(playerId, assistantId, longText(120));
    }

    private static String longText(int units) {
        return "x".repeat(units);
    }

    private static boolean wire(ChatMessage row, String eventId) {
        return row != null && row.getWireEventIds() != null && row.getWireEventIds().contains(eventId);
    }
}