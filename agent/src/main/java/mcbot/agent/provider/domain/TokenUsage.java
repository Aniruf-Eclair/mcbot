package mcbot.agent.provider.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Effective input includes cache reads and writes. Unknown counts stay null. */
@Data
public class TokenUsage implements BasicResult {
    private Integer inputTokens;
    private Integer outputTokens;
    private Integer totalTokens;
    private Integer cacheReadTokens;
    private Integer cacheWriteTokens;
    private Integer cacheMissTokens;
    private Integer reasoningTokens;
}
