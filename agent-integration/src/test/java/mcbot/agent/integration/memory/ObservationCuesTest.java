package mcbot.agent.integration.memory;

import static org.junit.Assert.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import mcbot.agent.memory.domain.ObservationInformationKey;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.memory.domain.ObservationSourceKeys;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.information.domain.VisualSample;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class ObservationCuesTest {
    @Test
    public void bindingHandleStabilityControlsGeneration() {
        var cues = new ObservationCues();
        AnirufRef first = ref("overworld", UUID.randomUUID());
        AnirufRef rebound = ref("overworld", UUID.randomUUID());
        long gen1 = generation(cues, first, 1L);
        long gen1Again = generation(cues, first, 2L);
        long gen2 = generation(cues, rebound, 3L);
        assertEquals(gen1, gen1Again);
        assertNotEquals(gen1, gen2);
    }

    @Test
    public void fromProducesOpaqueSourceRefWithoutInformationKey() {
        var cues = new ObservationCues();
        UUID ownerId = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        AnirufRef owner = ref("overworld", ownerId);
        var subject = new SubjectKey("overworld", other, null);
        var refs = new LinkedHashMap<SubjectKey, String>();
        refs.put(subject, "sheep");
        var list = cues.from(sample(owner, 9L, refs));
        assertEquals(1, list.size());
        var source = list.get(0);
        assertNotNull(source.getSourceRef());
        assertNull(source.getInformationKey());
        assertTrue(source.getSourceRef().contains("VISIBILITY"));
        assertEquals("overworld", source.getMemoryRegion());
        assertEquals(Map.of("clock", ObservationSourceKeys.CLOCK_SERVER_TICK), source.getMemoryStructured());
        assertEquals("location", source.getMemoryContentKind());
        assertEquals("visual_identity", source.getMemoryRetentionReason());
    }

    @Test
    public void opaqueSourceRefAlignsWithLegacyArchiveScope() {
        var cues = new ObservationCues();
        UUID ownerId = UUID.randomUUID();
        UUID entity = UUID.randomUUID();
        AnirufRef owner = ref("overworld", ownerId);
        var subject = new SubjectKey("overworld", entity, null);
        var refs = new LinkedHashMap<SubjectKey, String>();
        refs.put(subject, "sheep");
        ObservationSource produced = cues.from(sample(owner, 4L, refs)).get(0);
        var legacyKey = new ObservationInformationKey("overworld", entity, "VISIBILITY", null);
        var legacy = new ObservationSource(
                null,
                produced.getBindingGeneration(),
                "legacy-sample",
                legacyKey,
                1L,
                null,
                null,
                null,
                "overworld",
                null,
                null);
        assertEquals(ObservationSourceKeys.impressionId(legacy), ObservationSourceKeys.impressionId(produced));
    }

    private static long generation(ObservationCues cues, AnirufRef binding, long tick) {
        UUID other = UUID.randomUUID();
        var refs = Map.of(new SubjectKey(binding.dimensionKey(), other, null), "marker");
        return cues.from(sample(binding, tick, refs)).get(0).getBindingGeneration();
    }

    private static AnirufRef ref(String dimension, UUID id) {
        return new AnirufRef(new EntityRef(id, dimension));
    }

    private static VisualSample sample(AnirufRef binding, long tick, Map<SubjectKey, String> refs) {
        return new VisualSample(binding, tick, null, null, null, false, null, refs, Map.of(), Map.of());
    }
}