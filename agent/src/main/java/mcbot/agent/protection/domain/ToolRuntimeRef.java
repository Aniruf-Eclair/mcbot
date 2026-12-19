package mcbot.agent.protection.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

/** In-flight public tool identity before outcome transcript lines exist. */
@Data
public final class ToolRuntimeRef implements BasicResult {
    private final String queryId;
    private final String invocationId;
}