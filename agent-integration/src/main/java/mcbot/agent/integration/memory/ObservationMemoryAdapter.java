package mcbot.agent.integration.memory;

import java.util.Map;
import java.util.UUID;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.memory.domain.ObservationSourceKeys;
import mcbot.common.information.enums.ParamTag;

/** Maps MC visual references into agent-neutral observation cues (opaque source ref + display hints). */
final class ObservationMemoryAdapter {
    private static final String VISIBILITY_ATTRIBUTE = ParamTag.VISIBILITY.name();
    private static final String DEFAULT_MEMORY_TEXT = "曾观察到该实体，当前位置和状态需重新核验。";
    private static final String RETENTION_VISUAL_IDENTITY = "visual_identity";

    private ObservationMemoryAdapter() {}

    static ObservationSource visualIdentity(
            long bindingGeneration,
            String sampleId,
            long observedTick,
            String dimension,
            UUID identity) {
        String sourceRef = bindingGeneration
                + ":" + dimension
                + ":" + identity
                + ":" + VISIBILITY_ATTRIBUTE
                + ":" + null;
        return new ObservationSource(
                null,
                bindingGeneration,
                sampleId,
                null,
                observedTick,
                sourceRef,
                DEFAULT_MEMORY_TEXT,
                Map.of("clock", ObservationSourceKeys.CLOCK_SERVER_TICK),
                dimension,
                "location",
                RETENTION_VISUAL_IDENTITY);
    }
}