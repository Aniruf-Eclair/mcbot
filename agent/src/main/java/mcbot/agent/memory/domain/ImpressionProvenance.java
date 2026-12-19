package mcbot.agent.memory.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

/** Snapshot pointer for consistency checks; {@code revision} is not a session-generation substitute. */
@Data
public final class ImpressionProvenance implements BasicParam {
    private final String archiveId;
    private final String boundary;
    private final Long revision;
    private final Long sessionGeneration;
}