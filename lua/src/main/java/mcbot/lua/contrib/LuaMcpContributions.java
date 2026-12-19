package mcbot.lua.contrib;

import java.util.List;
import mcbot.common.contrib.ToolContributionIndex;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.registry.McpToolRegistry;

/** Supplies {@link Group#LUA} {@code @McpTool} classes to merge into {@link mcbot.McpToolContributions}. */
public final class LuaMcpContributions {
    private final ToolContributionIndex index;

    private LuaMcpContributions(ToolContributionIndex index) {
        this.index = index;
    }

    public static LuaMcpContributions load(ClassLoader loader) {
        return new LuaMcpContributions(ToolContributionIndex.load(loader));
    }

    public List<List<Class<?>>> mcpGroups() {
        return index.groupsOnly(Group.LUA);
    }
}