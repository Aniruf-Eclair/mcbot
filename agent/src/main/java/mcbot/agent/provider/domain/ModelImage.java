package mcbot.agent.provider.domain;

import lombok.Data;
import lombok.ToString;
import mcbot.common.basic.BasicParam;

/** Request-local PNG and its legend. Never part of conversation history or summaries. */
@Data
@ToString(onlyExplicitlyIncluded = true)
public final class ModelImage implements BasicParam {
    private final transient byte[] png;
    private final transient String caption;
}
