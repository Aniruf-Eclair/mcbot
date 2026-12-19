package mcbot.agent.integration.protection;

import static org.junit.Assert.*;

import java.util.Set;
import mcbot.agent.protection.ContextProtection;
import mcbot.agent.protection.ContextWorkDependencies;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import org.junit.Test;

public class WorkLeaseReleaseTest {
    @Test
    public void releaseEndedWorkRemovesOnlyMatchingWorkLease() {
        var protection = new ContextProtection();
        new ContextWorkDependencies(protection).registerWork("house", "task:house", Set.of("e1"), "house");
        protection.register(ProtectionLease.builder()
                .leaseId("constraint")
                .subset(ProtectionSubset.CONSTRAINT)
                .owner("constraint:c")
                .reason(ProtectionReason.PLAYER_CONSTRAINT)
                .eventIds(Set.of("e1"))
                .sessionGeneration(protection.sessionGeneration())
                .build());
        int released = protection.releaseEndedWork(lease -> "house".equals(lease.getLeaseId()));
        assertEquals(1, released);
        assertTrue(protection.aggregateEventIds().contains("e1"));
        protection.release("constraint");
        assertFalse(protection.aggregateEventIds().contains("e1"));
    }
}