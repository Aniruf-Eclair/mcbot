package mcbot.agent.protection;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.context.domain.QueryWindowProtection;
import org.junit.Test;

public class ConversationWindowProtectionTest extends AgentTest {
    @Test
    public void workEvidenceAt138TokenBudgetIncludesWorkNotOnlyCurrent() {
        var work = turn("work-player", "work-assistant", "house blueprint");
        var messages = new ArrayList<ChatMessage>();
        messages.addAll(PublicChatProjection.history(work));
        for (int i = 0; i < 6; i++) {
            messages.addAll(PublicChatProjection.history(
                    turn("filler-p" + i, "filler-a" + i, "filler".repeat(40))));
        }
        messages.add(PublicChatProjection.current(
                new PublicChatLine("current-player", null, "Dev", "now"), "", null));

        var hint = new QueryWindowProtection();
        hint.setEventIds(Set.of("work-player", "work-assistant"));
        int workPlayerAssistant = ConversationWindow.estimateTokens(
                List.of(messages.get(0), messages.get(1)), "", List.of());
        int currentOnly = ConversationWindow.estimateTokens(
                List.of(messages.get(messages.size() - 1)), "", List.of());
        int budget = workPlayerAssistant + currentOnly + 8;
        assertTrue(budget >= 130 && budget <= 160);
        var window = ConversationWindow.forQuery(messages, "", List.of(), budget, 32_000, hint);
        assertTrue(window.stream().anyMatch(row -> contains(row, "work-player")));
        assertTrue(window.stream().anyMatch(row -> contains(row, "current-player")));
        assertFalse(window.stream().anyMatch(row -> contains(row, "filler-p0")));
    }

    @Test
    public void protectedHistorySurvivesTightBudget() {
        var protectedTurn = turn("protected-player", "protected-assistant", "protected text");
        var recent = turn("recent-player", "recent-assistant", "recent");
        var messages = new ArrayList<ChatMessage>();
        messages.addAll(PublicChatProjection.history(protectedTurn));
        messages.addAll(PublicChatProjection.history(recent));
        messages.add(PublicChatProjection.current(
                new PublicChatLine("current-player", null, "Dev", "now"), "", null));

        var hint = new QueryWindowProtection();
        hint.setEventIds(Set.of("protected-player", "protected-assistant"));
        int protectedOnly = ConversationWindow.estimateTokens(
                List.of(messages.get(0), messages.get(1), messages.get(messages.size() - 1)), "", List.of());
        int recentOnly = ConversationWindow.estimateTokens(
                List.of(messages.get(2), messages.get(3)), "", List.of());
        int tight = protectedOnly + Math.max(128, recentOnly / 2);
        var with = ConversationWindow.forQuery(messages, "", List.of(), tight, 32_000, hint);
        assertTrue(with.stream().anyMatch(row -> contains(row, "protected-player")));
        assertTrue(with.stream().anyMatch(row -> contains(row, "current-player")));
    }

    @Test
    public void openToolChainSurvivesWindowing() {
        var invocation = "call-1";
        ChatMessage user = PublicChatProjection.preview("<Dev> go", "");
        ChatMessage assistant = new ChatMessage();
        assistant.setRole("assistant");
        assistant.setContent("ok");
        ToolCall call = new ToolCall();
        call.setId(invocation);
        call.setName("move_to");
        assistant.setToolCalls(List.of(call));
        ChatMessage receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setToolCallId(invocation);
        receipt.setName("move_to");
        receipt.setContent("done");

        var hint = new QueryWindowProtection();
        hint.setToolInvocationIds(Set.of(invocation));
        var messages = List.of(user, assistant, receipt);
        int budget = ConversationWindow.estimateTokens(messages, "", List.of()) + 1;
        var window = ConversationWindow.forQuery(messages, "", List.of(), budget, 32_000, hint);
        assertEquals(3, window.size());
    }

    private static boolean contains(ChatMessage row, String eventId) {
        return row != null && row.getWireEventIds() != null && row.getWireEventIds().contains(eventId);
    }

    private static PublicChatTurn turn(String playerId, String assistantId, String text) {
        return new PublicChatTurn(
                new PublicChatLine(playerId, null, "A", text),
                new PublicChatLine(assistantId, null, null, "a"),
                false,
                List.of(),
                false);
    }
}