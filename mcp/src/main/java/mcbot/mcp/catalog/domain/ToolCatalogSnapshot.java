package mcbot.mcp.catalog.domain;

import java.util.Map;
import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Complete registration order. ToolSelection binds a caller-visible subset to this publication. */
@Data
public final class ToolCatalogSnapshot implements BasicResult {
    private final String epoch;
    private final Long revision;
    private final Map<String, ToolDefinition> tools;
}
