package mcbot.mcp.catalog;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.Getter;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.domain.ToolFieldRestriction;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.exception.McpException;

/**
 * A server-side caller chooses its tools once, before advertising them. Only definitions
 * from the original publication can be selected. Request arguments never carry authority.
 */
@Getter
public final class ToolSelection {
    private final ToolCatalogSnapshot snapshot;
    private final List<ToolDefinition> tools;
    private final Map<String, ToolFieldRestriction> restrictions;

    public ToolSelection(ToolCatalogSnapshot snapshot, Predicate<ToolDefinition> authorized) {
        this(snapshot, authorized, Map.of());
    }

    public ToolSelection(ToolCatalogSnapshot snapshot, Predicate<ToolDefinition> authorized,
                         Map<ToolCapability, ToolFieldRestriction> byCapability) {
        this.snapshot = snapshot;
        var selected = snapshot.getTools().values().stream().filter(authorized).toList();
        var limits = new LinkedHashMap<String, ToolFieldRestriction>();
        for (var tool : selected) {
            if (tool.getCapability() == null) continue;
            var rule = byCapability.get(tool.getCapability());
            if (rule != null) limits.put(tool.getName(),
                    new ToolFieldRestriction(Set.copyOf(rule.getExcluded()), rule.getDescription()));
        }
        restrictions = Map.copyOf(limits);
        tools = limits.isEmpty() ? selected : selected.stream().map(this::project).toList();
    }

    private ToolDefinition project(ToolDefinition tool) {
        var rule = restrictions.get(tool.getName());
        if (rule == null) return tool;
        var schema = new LinkedHashMap<>(tool.getInputSchema());
        if (schema.get("required") instanceof List<?> required
                && !Collections.disjoint(required, rule.getExcluded())) {
            throw McpException.invalidState("Cannot exclude a required tool argument");
        }
        if (schema.get("properties") instanceof Map<?, ?> properties) {
            var fields = new LinkedHashMap<>(properties);
            fields.keySet().removeAll(rule.getExcluded());
            schema.put("properties", Collections.unmodifiableMap(fields));
        }
        // Full skills can document unavailable operations. Do not create a new skill or reader grant.
        var skill = tool.getSkill() == null && tool.getAgentSkill() == null ? null : rule.getDescription();
        return new ToolDefinition(tool.getName(), rule.getDescription(), tool.getContributionGroup(),
                tool.getCapability(), Collections.unmodifiableMap(schema), skill, null);
    }
}
