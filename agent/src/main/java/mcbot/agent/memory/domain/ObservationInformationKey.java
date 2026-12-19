package mcbot.agent.memory.domain;

import java.util.UUID;
import lombok.Data;
import mcbot.common.basic.BasicParam;

/**
 * Legacy archive-only subject key ({@code information_key} in stored impressions). New observation cues use
 * {@link ObservationSource#getSourceRef()} and leave {@link ObservationSource#getInformationKey()} unset.
 * Agent code must not construct this type for new writes.
 */
@Data
public final class ObservationInformationKey implements BasicParam {
    private final String dimension;
    private final UUID identity;
    private final String attribute;
    private final String role;
}