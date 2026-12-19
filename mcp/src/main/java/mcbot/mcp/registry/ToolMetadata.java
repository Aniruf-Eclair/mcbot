package mcbot.mcp.registry;

import com.google.gson.JsonObject;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.annotation.Skill;
import mcbot.mcp.skill.SkillResources;
import mcbot.mcp.wire.ModJson;

/** Build the JVM model projection and attach optional skill text to the MCP descriptor. */
final class ToolMetadata {
    private ToolMetadata() {}

    static ToolDefinition describe(String name, Method method, McpTool tool, Group contribution,
                                   ClassLoader loader, JsonObject schema) {
        Skill skill = method.getAnnotation(Skill.class);
        String markdown = skill == null ? null
                : SkillResources.loadMarkdown(loader, SkillResources.relativePath(skill, method));
        String agentMarkdown = skill == null || skill.agent().isBlank() ? null
                : SkillResources.loadMarkdown(loader, SkillResources.relativePath(skill, method, skill.agent()));
        String description = SkillResources.resolveCatalogDescription(method, markdown, tool.description());

        var model = schema.deepCopy();
        var properties = model.getAsJsonObject("properties");
        var required = model.getAsJsonArray("required");
        for (String key : tool.agentExclude()) {
            if (properties != null) properties.remove(key);
            if (required != null) required.asList().removeIf(item -> key.equals(item.getAsString()));
        }
        return new ToolDefinition(name, description, contribution, tool.agentCapability(),
                immutableSchema(ModJson.toMap(model)), markdown, agentMarkdown);
    }

    private static Map<String, Object> immutableSchema(Map<?, ?> fields) {
        var result = new LinkedHashMap<String, Object>();
        fields.forEach((key, value) -> result.put((String) key, immutableValue(value)));
        return Collections.unmodifiableMap(result);
    }

    private static Object immutableValue(Object value) {
        if (value instanceof Map<?, ?> fields) return immutableSchema(fields);
        if (value instanceof List<?> list) return list.stream().map(ToolMetadata::immutableValue).toList();
        return value;
    }

    static void addSkills(JsonObject descriptor, ToolDefinition tool) {
        if (tool.getSkill() == null && tool.getAgentSkill() == null) return;
        var meta = new JsonObject();
        if (tool.getSkill() != null) meta.addProperty("mcbot/skill", tool.getSkill());
        if (tool.getAgentSkill() != null) meta.addProperty("mcbot/skill/agent", tool.getAgentSkill());
        descriptor.add("_meta", meta);
    }
}
