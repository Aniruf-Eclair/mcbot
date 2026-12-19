package mcbot.mcp.catalog.domain;

import java.util.Map;
import lombok.Data;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.common.basic.BasicResult;
import mcbot.common.contrib.ToolContributionIndex.Group;

/** The input schema is the model projection. The full binding schema stays in MCP. */
@Data
public final class ToolDefinition implements BasicResult {
    private final String name;
    private final String description;
    private final Group contributionGroup;
    private final ToolCapability capability;
    private final Map<String, Object> inputSchema;
    private final String skill;
    private final String agentSkill;
}
