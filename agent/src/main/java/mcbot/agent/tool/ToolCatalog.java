package mcbot.agent.tool;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.domain.ToolFieldRestriction;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.compat.DefaultJsonNameMatcher;
import mcbot.common.compat.NameMatchKind;

public final class ToolCatalog {
    public static final ToolPolicyParam PUBLIC_CHAT = new ToolPolicyParam(true, false, false);
    public static final ToolPolicyParam PUBLIC_OBSERVATION = new ToolPolicyParam(true, false, false, true);
    private static final Map<ToolCapability, ToolFieldRestriction> OBSERVATION_LIMITS = Map.of(
            ToolCapability.PERCEPTION, new ToolFieldRestriction(Set.of("look_at"),
                    "按 sections 只读观察伙伴及周围环境。direction 仅筛选当前视野，未采到不代表不存在。"));

    private ToolCatalog() {}

    public static boolean isMovement(ToolCapability capability) {
        return capability == ToolCapability.MOVE_TO || capability == ToolCapability.WALK;
    }

    public static boolean isWalk(ToolCapability capability) {
        return capability == ToolCapability.WALK;
    }

    public static boolean isMoveTo(ToolCapability capability) {
        return capability == ToolCapability.MOVE_TO;
    }

    public static boolean isCommand(ToolCapability capability) {
        return capability == ToolCapability.COMMAND;
    }

    public static boolean isPerception(ToolCapability capability) {
        return capability == ToolCapability.PERCEPTION;
    }

    public static boolean isReadOnlyObservation(ToolDefinition tool, Set<String> fields) {
        return tool != null && tool.getContributionGroup() == Group.SENSE && isPerception(tool.getCapability())
                && Collections.disjoint(fields, OBSERVATION_LIMITS.get(tool.getCapability()).getExcluded());
    }

    public static boolean isLegacyMovement(String name) {
        return "walk_to".equals(name) || "walk_relative".equals(name);
    }

    public static ToolCapability capability(String name, Map<String, ToolCapability> capabilities) {
        if (name == null || capabilities == null) return ToolCapability.NONE;
        return capabilities.getOrDefault(name, ToolCapability.NONE);
    }

    public static ToolCapability capability(String name, Collection<ToolDefinition> tools) {
        if (name == null || tools == null) return ToolCapability.NONE;
        for (var tool : tools) {
            if (name.equals(tool.getName())) return tool.getCapability();
        }
        return ToolCapability.NONE;
    }

    public static Map<String, ToolCapability> capabilityIndex(Collection<ToolDefinition> tools) {
        if (tools == null) return Map.of();
        return tools.stream().collect(Collectors.toUnmodifiableMap(ToolDefinition::getName, ToolDefinition::getCapability,
                (left, right) -> left));
    }

    public static String movementSpelling(String name, Map<String, ToolCapability> capabilities) {
        if (name == null || capabilities == null) return null;
        List<String> movementNames = capabilities.entrySet().stream()
                .filter(entry -> isMovement(entry.getValue()))
                .map(Map.Entry::getKey)
                .toList();
        return DefaultJsonNameMatcher.INSTANCE.match(name, movementNames,
                Function.identity(), NameMatchKind.TOOL).unique();
    }

    /** Discovery and in-process dispatch apply the same policy to a single world snapshot. */
    public static ToolSelection select(ToolCatalogSnapshot snapshot, ToolPolicyParam policy) {
        return new ToolSelection(snapshot, tool -> visible(tool, policy),
                policy != null && policy.isObservationOnly() ? OBSERVATION_LIMITS : Map.of());
    }

    public static List<ToolDefinition> modelTools(ToolCatalogSnapshot snapshot, ToolPolicyParam policy) {
        return select(snapshot, policy).getTools();
    }

    /** Ordinary player chat is restricted. Direct and non-chat callers use the in-process catalog. */
    public static boolean visible(ToolDefinition tool, ToolPolicyParam policy) {
        if (tool == null || policy == null) return false;
        var group = tool.getContributionGroup();
        if (!policy.isChat() || policy.isDirect()) return true;
        if (isLegacyMovement(tool.getName())) return false;
        var capability = tool.getCapability();
        if (capability == ToolCapability.WALK || capability == ToolCapability.COMMAND) return false;
        if (capability == ToolCapability.TASK_QUEUE) return !policy.isObservationOnly();
        if (capability == ToolCapability.MOVE_TO) return !policy.isObservationOnly() && group == Group.ACTION;
        if (policy.isObservationOnly()) return group == Group.SENSE;
        return group == Group.SENSE || group == Group.CHAT;
    }
}
