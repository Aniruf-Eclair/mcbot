package mcbot.agent.task.domain;

import lombok.Data;
import lombok.NonNull;
import lombok.experimental.Accessors;
import mcbot.task.spec.TaskSpec;

/** A single session operation, either opening the workspace or processing one turn. */
@Data
@Accessors(fluent = true)
public final class AgentQueryTaskSpec implements TaskSpec {
    @NonNull private final Runnable work;
    private final Integer total = 1;
}
