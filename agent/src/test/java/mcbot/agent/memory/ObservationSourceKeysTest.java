package mcbot.agent.memory;

import static org.junit.Assert.*;

import java.util.Map;
import java.util.UUID;
import mcbot.agent.memory.domain.ObservationInformationKey;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.memory.domain.ObservationSourceKeys;
import org.junit.Test;

public class ObservationSourceKeysTest {
    private static final UUID ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    public void legacyAndOpaqueSourceShareOneImpressionId() {
        var legacyKey = new ObservationInformationKey("overworld", ID, "VISIBILITY", null);
        var legacy = new ObservationSource(null, 1L, "s1", legacyKey, 10L, null, null, null, "overworld", null, null);
        String scope = "1:overworld:" + ID + ":VISIBILITY:null";
        var opaque = new ObservationSource(
                null,
                1L,
                "s2",
                null,
                20L,
                scope,
                "text",
                Map.of("clock", ObservationSourceKeys.CLOCK_SERVER_TICK),
                "overworld",
                "location",
                "visual_identity");
        assertEquals(ObservationSourceKeys.impressionId(legacy), ObservationSourceKeys.impressionId(opaque));
    }

    @Test
    public void sourceRefWinsOverLegacyInformationKeyForDedupe() {
        var mismatchedKey = new ObservationInformationKey("nether", ID, "POSITION", "SELF");
        String scope = "1:overworld:" + ID + ":VISIBILITY:null";
        var mixed = new ObservationSource(
                null, 1L, "s", mismatchedKey, 1L, scope, null, null, null, null, null);
        var opaqueOnly = new ObservationSource(
                null, 1L, "s2", null, 2L, scope, null, null, null, null, null);
        assertEquals(ObservationSourceKeys.impressionId(mixed), ObservationSourceKeys.impressionId(opaqueOnly));
        assertEquals(scope, ObservationSourceKeys.canonicalScope(mixed));
    }

    @Test
    public void distinctAttributeProducesDistinctIds() {
        var first = new ObservationSource(
                null,
                1L,
                "a",
                new ObservationInformationKey("overworld", ID, "VISIBILITY", null),
                1L,
                null,
                null,
                null,
                null,
                null,
                null);
        var second = new ObservationSource(
                null,
                1L,
                "b",
                new ObservationInformationKey("overworld", ID, "POSITION", null),
                2L,
                null,
                null,
                null,
                null,
                null,
                null);
        assertNotEquals(ObservationSourceKeys.impressionId(first), ObservationSourceKeys.impressionId(second));
    }

    @Test
    public void sampleIdDoesNotAffectImpressionId() {
        var key = new ObservationInformationKey("overworld", ID, "VISIBILITY", null);
        var one = new ObservationSource(null, 1L, "sample-a", key, 10L, null, null, null, null, null, null);
        var two = new ObservationSource(null, 1L, "sample-b", key, 99L, null, null, null, null, null, null);
        assertEquals(ObservationSourceKeys.impressionId(one), ObservationSourceKeys.impressionId(two));
    }

    @Test
    public void legacyArchiveScopeStillResolvesImpressionId() {
        var observation = new ObservationSource(
                null, 2L, "local:visual:x", new ObservationInformationKey("nether", ID, "VISIBILITY", null), 40L,
                null, null, null, "nether", null, null);
        assertNotNull(ObservationSourceKeys.impressionId(observation));
    }
}