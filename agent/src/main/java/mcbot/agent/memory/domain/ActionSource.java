package mcbot.agent.memory.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

/** Public-chat tool outcome reference after {@code finish}. */
@Data
public final class ActionSource implements BasicParam {
    private final String outcomeEventId;
    private final Integer sequence;
}