package mcbot.agent.context.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class PublicChatSummaryInput implements BasicParam {
    private final List<PublicChatTurn> turns;
    private final Integer maxTokens;
}
