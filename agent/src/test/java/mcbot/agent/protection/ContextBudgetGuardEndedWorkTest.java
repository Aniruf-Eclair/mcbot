package mcbot.agent.protection;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import org.junit.Test;

public class ContextBudgetGuardEndedWorkTest extends AgentTest {
    @Test
    public void tierAEndedPredicateReleasesOnlyMatchingWorkLease() {
        var protection = new ContextProtection();
        protection.register(ProtectionLease.builder()
                .leaseId("active")
                .subset(ProtectionSubset.WORK)
                .owner("task:run")
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(Set.of("keep"))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        protection.register(ProtectionLease.builder()
                .leaseId("ended")
                .subset(ProtectionSubset.WORK)
                .owner("task:done")
                .reason(ProtectionReason.WORK_DEPENDENCY)
                .eventIds(Set.of("drop"))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        int released = protection.releaseEndedWork(lease -> "ended".equals(lease.getLeaseId()));
        assertEquals(1, released);
        assertTrue(protection.aggregateEventIds().contains("keep"));
        assertFalse(protection.aggregateEventIds().contains("drop"));
    }
}