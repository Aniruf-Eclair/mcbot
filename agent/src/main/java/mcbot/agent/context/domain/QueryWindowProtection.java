package mcbot.agent.context.domain;

import java.util.Set;
import lombok.Data;
import mcbot.common.basic.BasicParam;

/** EventId and open tool invocation ids that must survive conversation windowing. */
@Data
public class QueryWindowProtection implements BasicParam {
    private Set<String> eventIds = Set.of();
    private Set<String> toolInvocationIds = Set.of();

    public boolean isEmpty() {
        return (eventIds == null || eventIds.isEmpty())
                && (toolInvocationIds == null || toolInvocationIds.isEmpty());
    }
}