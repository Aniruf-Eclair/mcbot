package mcbot.agent.protection;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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

/** M1.3 user acceptance failures — production-order regressions. */
public class ContextProtectionM13RegressionTest extends AgentTest {
    @Test
    public void protectCloseProtectCloseKeepsBothBatchesUntilQueryRelease() {
        var protection = new ContextProtection();
        String queryId = UUID.randomUUID().toString();
        protection.protectOpenToolChain(
                queryId, Set.of("player"), List.of(new ToolRuntimeRef(queryId, queryId + ":1")));
        protection.protectOpenToolChain(
                queryId, Set.of("player"), List.of(new ToolRuntimeRef(queryId, queryId + ":2")));

        var messages = protectCloseProtectCloseConversation(queryId);
        var hint = protection.queryWindowProtection();
        assertEquals(Set.of(queryId + ":1", queryId + ":2"), hint.getToolInvocationIds());

        int essential = ConversationWindow.estimateTokens(
                List.of(messages.get(0), messages.get(1), messages.get(2), messages.get(4), messages.get(5), messages.get(6)),
                "",
                List.of());
        int budget = essential + 4;
        var window = ConversationWindow.forQuery(messages, "", List.of(), budget, 32_000, hint);
        assertEquals(2, window.stream().filter(row -> "tool".equals(row.getRole())).count());

        protection.releaseToolQuery(queryId);
        assertTrue(protection.aggregateToolRuntimeRefs().isEmpty());
    }

    @Test
    public void duplicateProviderToolCallIdsKeepBothBatches() {
        String providerId = "provider-dup";
        String queryId = UUID.randomUUID().toString();
        String keyA = queryId + ":1";
        String keyB = queryId + ":2";
        var messages = new ArrayList<ChatMessage>();
        messages.add(PublicChatProjection.preview("<Dev> one", ""));
        messages.addAll(runtimeToolRound(providerId, keyA, "first"));
        messages.add(PublicChatProjection.preview("<Dev> two", ""));
        messages.addAll(runtimeToolRound(providerId, keyB, "second"));
        messages.add(PublicChatProjection.current(new PublicChatLine("player", null, "Dev", "now"), "", null));

        var hint = new QueryWindowProtection();
        hint.setToolInvocationIds(Set.of(keyA, keyB));
        int budget = ConversationWindow.estimateTokens(
                List.of(
                        messages.get(0),
                        messages.get(1),
                        messages.get(2),
                        messages.get(4),
                        messages.get(5),
                        messages.get(6)),
                "",
                List.of()) + 6;
        var window = ConversationWindow.forQuery(messages, "", List.of(), budget, 32_000, hint);
        assertEquals(2, window.stream().filter(row -> "tool".equals(row.getRole())).count());
    }

    @Test
    public void assistantOnlyLeaseKeepsPlayerExchange() {
        var turn = turn("pair-player", "pair-assistant", "work");
        var messages = new ArrayList<ChatMessage>();
        messages.addAll(PublicChatProjection.history(turn));
        messages.add(PublicChatProjection.current(new PublicChatLine("current", null, "Dev", "now"), "", null));

        var hint = new QueryWindowProtection();
        hint.setEventIds(Set.of("pair-assistant"));
        int budget = ConversationWindow.estimateTokens(messages, "", List.of());
        var window = ConversationWindow.forQuery(messages, "", List.of(), budget, 32_000, hint);
        assertTrue(window.stream().anyMatch(row -> wire(row, "pair-player")));
        assertTrue(window.stream().anyMatch(row -> wire(row, "pair-assistant")));
    }

    @Test
    public void missingProtectedEventRejectedDespiteSmallWindow() {
        var protection = new ContextProtection();
        protection.register(
                mcbot.agent.protection.domain.ProtectionLease.builder()
                    .leaseId("w")
                    .subset(mcbot.agent.protection.enums.ProtectionSubset.WORK)
                    .owner("task:1")
                    .reason(mcbot.agent.protection.enums.ProtectionReason.WORK_DEPENDENCY)
                    .eventIds(Set.of("missing-event"))
                    .sessionGeneration(protection.sessionGeneration())
                    .build());
        var protectedLine = PublicChatProjection.history(turn("missing-event", "missing-a", "evidence")).get(0);
        ChatMessage current = PublicChatProjection.current(new PublicChatLine("c", null, "Dev", "x"), "", null);
        assertThrows(
                AgentException.class,
                () -> ProtectionSatisfaction.requireSatisfied(
                        List.of(current), protection, List.of(protectedLine, current)));
    }

  @Test
  public void archiveCandidateDiscardedWhenRemovableShrinksBelowSnapshot() {
    var protection = new ContextProtection();
    protection.register(
        mcbot.agent.protection.domain.ProtectionLease.builder()
            .leaseId("w")
            .subset(mcbot.agent.protection.enums.ProtectionSubset.WORK)
            .owner("task:1")
            .reason(mcbot.agent.protection.enums.ProtectionReason.WORK_DEPENDENCY)
            .eventIds(Set.of("p0"))
            .sessionGeneration(protection.sessionGeneration())
            .build());
    var older = List.of(
        turn("p0", "a0", "one"),
        turn("p1", "a1", "two"),
        turn("p2", "a2", "three"));
    int removable = mcbot.agent.context.ProtectedEvents.maxArchivablePrefix(
        older, protection.aggregateCompactionEventIds(), 0);
    assertEquals(0, removable);
    assertTrue(removable < older.size());
  }

    private static List<ChatMessage> protectCloseProtectCloseConversation(String queryId) {
        var messages = new ArrayList<ChatMessage>();
        messages.add(PublicChatProjection.preview("<Dev> batch1", ""));
        messages.addAll(runtimeToolRound("wire-a", queryId + ":1", "r1"));
        messages.add(PublicChatProjection.preview("<Dev> " + "pad".repeat(60), ""));
        messages.addAll(runtimeToolRound("wire-b", queryId + ":2", "r2-body"));
        messages.add(PublicChatProjection.current(new PublicChatLine("player", null, "Dev", "now"), "", null));
        return messages;
    }

    private static List<ChatMessage> runtimeToolRound(String providerId, String runtimeKey, String body) {
        ChatMessage assistant = new ChatMessage();
        assistant.setRole("assistant");
        assistant.setContent("go");
        ToolCall call = new ToolCall();
        call.setId(providerId);
        call.setRuntimeInvocationId(runtimeKey);
        call.setName("move_to");
        assistant.setToolCalls(List.of(call));
        ChatMessage receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setToolCallId(providerId);
        receipt.setRuntimeInvocationId(runtimeKey);
        receipt.setName("move_to");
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

    private static boolean wire(ChatMessage row, String eventId) {
        return row != null && row.getWireEventIds() != null && row.getWireEventIds().contains(eventId);
    }
}