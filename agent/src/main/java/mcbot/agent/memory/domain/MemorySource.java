package mcbot.agent.memory.domain;

import lombok.Data;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.common.basic.BasicParam;

/** Exactly one of chat, action, or observation is populated for a given {@link #kind}. */
@Data
public final class MemorySource implements BasicParam {
    private final MemorySourceKind kind;
    private final ChatSource chat;
    private final ActionSource action;
    private final ObservationSource observation;
}