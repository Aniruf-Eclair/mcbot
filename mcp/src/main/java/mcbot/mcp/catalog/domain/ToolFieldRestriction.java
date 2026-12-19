package mcbot.mcp.catalog.domain;

import java.util.Set;
import lombok.Data;
import mcbot.common.basic.BasicParam;

/** Host-only exclusions of optional top-level arguments and the remaining operation's description. */
@Data
public final class ToolFieldRestriction implements BasicParam {
    private final Set<String> excluded;
    private final String description;
}
