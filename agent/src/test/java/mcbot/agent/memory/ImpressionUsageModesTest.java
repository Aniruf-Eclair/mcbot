package mcbot.agent.memory;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import mcbot.agent.memory.domain.UsageModeParam;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.UsageMode;
import org.junit.Test;

public class ImpressionUsageModesTest extends AgentTest {
    private static final long NOW = 1_000_000L;
    private static final long FRESH = 300_000L;

    @Test
    public void worldStateFactRequiresValidClockWindow() {
        assertTrue(ImpressionUsageModes.worldStateVerificationFresh(NOW, NOW - 100L, FRESH));
        assertFalse(ImpressionUsageModes.worldStateVerificationFresh(NOW, NOW + 1L, FRESH));
        assertFalse(ImpressionUsageModes.worldStateVerificationFresh(0L, NOW - 100L, FRESH));
        assertFalse(ImpressionUsageModes.worldStateVerificationFresh(null, NOW - 100L, FRESH));
        assertFalse(ImpressionUsageModes.worldStateVerificationFresh(NOW, 0L, FRESH));
        assertFalse(ImpressionUsageModes.worldStateVerificationFresh(NOW, null, FRESH));
        assertFalse(ImpressionUsageModes.worldStateVerificationFresh(NOW, NOW - FRESH - 1L, FRESH));
    }

    @Test
    public void worldStateNeverFactWithFutureVerificationOrMissingNow() {
        var highQ = worldState(0.9, 0.1, NOW - 50L, NOW);
        assertEquals(UsageMode.FACT, ImpressionUsageModes.compute(highQ));

        assertNotEquals(
                UsageMode.FACT,
                ImpressionUsageModes.compute(worldState(0.9, 0.1, NOW + 50L, NOW)));
        assertNotEquals(
                UsageMode.FACT, ImpressionUsageModes.compute(worldState(0.9, 0.1, NOW - 50L, 0L)));
        assertNotEquals(
                UsageMode.FACT,
                ImpressionUsageModes.compute(worldState(0.9, 0.1, NOW - 50L, null)));
    }

    @Test
    public void lostOrIdentityOnlyNeverYieldsWorldStateFact() {
        var lost = new UsageModeParam(
                KnowledgeAttr.WORLD_STATE, null, 0.95, NOW - 10L, 0.1, EvidenceAvailability.LOST, NOW, FRESH);
        assertNotEquals(UsageMode.FACT, ImpressionUsageModes.compute(lost));

        var identityOnly = new UsageModeParam(
                KnowledgeAttr.WORLD_STATE,
                null,
                0.95,
                NOW - 10L,
                0.1,
                EvidenceAvailability.IDENTITY_ONLY,
                NOW,
                FRESH);
        assertNotEquals(UsageMode.FACT, ImpressionUsageModes.compute(identityOnly));
    }

    private static UsageModeParam worldState(double q, double tau, Long verifiedAt, Long nowMillis) {
        return new UsageModeParam(
                KnowledgeAttr.WORLD_STATE,
                null,
                q,
                verifiedAt,
                tau,
                EvidenceAvailability.RETRIEVABLE,
                nowMillis,
                FRESH);
    }
}