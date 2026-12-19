package mcbot.agent.context.domain;

import java.util.function.ToIntFunction;
import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class RecallParam implements BasicParam {
    private final PublicChatLine current;
    private final Integer maxTokens;
    private final ToIntFunction<String> estimate;
}
