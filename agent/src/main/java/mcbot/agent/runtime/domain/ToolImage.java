package mcbot.agent.runtime.domain;

import lombok.Data;
import lombok.ToString;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.common.basic.BasicResult;

/** Single-use rendering paired with one intact tool receipt, never transcript data. */
@Data
@ToString(onlyExplicitlyIncluded = true)
public final class ToolImage implements BasicResult {
    private final transient ModelImage image;
    private final transient String compactReceipt;
}
