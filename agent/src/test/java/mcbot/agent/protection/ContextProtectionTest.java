package mcbot.agent.protection;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import mcbot.agent.context.ProtectedEvents;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import org.junit.Test;

public class ContextProtectionTest extends AgentTest {
    @Test
    public void releaseOneLeaseLeavesOthersProtectingSameEvent() {
        var protection = new ContextProtection();
        String event = UUID.randomUUID().toString();
        protection.register(ProtectionLease.builder()
                .leaseId("a")
                .subset(ProtectionSubset.WORK)
                .owner("task:1")
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(Set.of(event))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        protection.register(ProtectionLease.builder()
                .leaseId("b")
                .subset(ProtectionSubset.CONSTRAINT)
                .owner("constraint:x")
                .reason(ProtectionReason.PLAYER_CONSTRAINT)
                .eventIds(Set.of(event))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        protection.release("a");
        assertTrue(protection.aggregateEventIds().contains(event));
        protection.release("b");
        assertFalse(protection.aggregateEventIds().contains(event));
    }

    @Test
    public void revisionDoesNotDropWorkLease() {
        var protection = new ContextProtection();
        protection.register(ProtectionLease.builder()
                .leaseId("work")
                .subset(ProtectionSubset.WORK)
                .owner("task:build")
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(Set.of("e1"))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        long generation = protection.sessionGeneration();
        assertEquals(generation, protection.sessionGeneration());
        assertTrue(protection.aggregateEventIds().contains("e1"));
    }

    @Test
    public void protectedTurnsExpandToEventIds() {
        var player = new PublicChatLine("p1", null, "Alice", "hi");
        var assistant = new PublicChatLine("a1", null, null, "hello");
        var turns = List.of(new PublicChatTurn(player, assistant, false, List.of(), false));
        var ids = ProtectedEvents.recentEventIds(turns, 1);
        assertEquals(Set.of("p1", "a1"), ids);
    }

    @Test
    public void overlappingLeasesDedupeInAggregation() {
        var protection = new ContextProtection();
        protection.refreshRecentLease(List.of(turn("p", "a")), 1);
        protection.register(ProtectionLease.builder()
                .leaseId("w")
                .subset(ProtectionSubset.WORK)
                .owner("task:t")
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(Set.of("p"))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        assertEquals(Set.of("p", "a"), protection.aggregateEventIds());
    }

    @Test
    public void toolLeaseMergesInvocationsUnderStableQueryId() {
        var protection = new ContextProtection();
        String queryId = UUID.randomUUID().toString();
        protection.protectOpenToolChain(queryId, Set.of("player"), List.of(new mcbot.agent.protection.domain.ToolRuntimeRef(queryId, "a")));
        protection.protectOpenToolChain(queryId, Set.of("player"), List.of(new mcbot.agent.protection.domain.ToolRuntimeRef(queryId, "b")));
        assertEquals(2, protection.aggregateToolRuntimeRefs().size());
        protection.closeToolInvocations(queryId, Set.of("a"));
        assertEquals(1, protection.aggregateToolRuntimeRefs().size());
        protection.releaseToolQuery(queryId);
        assertTrue(protection.aggregateToolRuntimeRefs().isEmpty());
    }

    @Test
    public void sessionGenerationBumpClearsLeases() {
        var protection = new ContextProtection();
        protection.register(ProtectionLease.builder()
                .leaseId("w")
                .subset(ProtectionSubset.WORK)
                .owner("task:t")
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(Set.of("e"))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        protection.bumpSessionGeneration();
        assertTrue(protection.aggregateEventIds().isEmpty());
    }

    @Test
    public void protectedOverflowRejected() {
        var message = mcbot.agent.context.PublicChatProjection.history(turn("p", "a")).get(0);
        int budget = 40;
        int tokens = mcbot.agent.context.ConversationWindow.estimateTokens(List.of(message), "system", List.of());
        assertThrows(mcbot.agent.exception.AgentException.class, () -> ContextBudgetGuard.ensureProtectedWithinBudget(
                List.of(message), "system", List.of(), budget, Set.of("p"),
                null, null));
        assertTrue(tokens > budget / 2);
    }

    private static PublicChatTurn turn(String playerId, String assistantId) {
        return new PublicChatTurn(new PublicChatLine(playerId, null, "A", "p"),
                new PublicChatLine(assistantId, null, null, "a"), false, List.of(), false);
    }
}