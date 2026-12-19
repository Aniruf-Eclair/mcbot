package mcbot.lua.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.lua.exception.LuaException;
import mcbot.lua.registry.LuaToolRegistry;
import mcbot.lua.runtime.LuaMethodBindings;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.domain.ToolFieldRestriction;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.compat.McpNameCompatibility;
import mcbot.mcp.wire.ModJson;

/** A read-only projection for one caller. The same names are used to install the script globals. */
public final class LuaMethodCatalog {
    public static final String API = "minecraft_lua_api";
    public static final String EXECUTE = "lua_execute";
    private static final String CONVENTION =
            "用一个具名表传参，数组下标从 1 开始。方法等待实际回执并返回表。用 return 返回一个值，nil 对应 null。";
    private final LuaToolRegistry registry;
    private final List<LuaToolRegistry.Entry> entries;
    private final Map<String, ToolFieldRestriction> restrictions;

    public LuaMethodCatalog(LuaToolRegistry registry, Set<String> allowed) {
        this(registry, allowed, Map.of());
    }

    public LuaMethodCatalog(LuaToolRegistry registry, Set<String> allowed,
                            Map<String, ToolFieldRestriction> restrictions) {
        this.registry = registry;
        this.restrictions = Map.copyOf(restrictions);
        entries = registry.luaEntries().stream().filter(entry -> allowed.contains(entry.meta().name())).toList();
    }

    public List<String> names() {
        return entries.stream().map(entry -> entry.meta().name()).toList();
    }

    public List<ToolDefinition> definitions() {
        if (entries.isEmpty()) return List.of();
        return List.of(new ToolDefinition(API, "不传 name 列出本轮可用的 Lua 方法，传 name 读取参数、调用约定和 Skill。",
                Group.LUA, ToolCapability.NONE, Map.of("type", "object", "additionalProperties", false,
                "properties", Map.of("name", Map.of("type", "string", "enum", names()))), null, null),
                new ToolDefinition(EXECUTE, "执行自己编写的受限 Lua 源码。先用 " + API + " 查可用方法。" + CONVENTION
                        + "每段最多调用 " + LuaMethodBindings.MAX_CALLS + " 次。仅支持源码，禁止运行玩家代码。",
                        Group.LUA, ToolCapability.NONE, Map.of("type", "object", "additionalProperties", false,
                        "properties", Map.of("source", Map.of("type", "string")), "required", List.of("source")),
                        null, null));
    }

    public LuaMethodBindings bind(BiFunction<String, JsonObject, JsonElement> dispatch) {
        return new LuaMethodBindings(names(), (name, fields) -> {
            var entry = entries.stream().filter(item -> name.equals(item.meta().name())).findFirst().orElseThrow();
            var properties = entry.schema().getAsJsonObject("inputSchema").getAsJsonObject("properties");
            var rule = restrictions.get(name);
            for (var field : fields.entrySet()) {
                if (rule != null && McpNameCompatibility.fields(field.getKey(), properties.keySet())
                        .candidates().stream().anyMatch(rule.getExcluded()::contains)) {
                    throw LuaException.invalidArgument("Unsupported Lua field");
                }
                var schema = properties.getAsJsonObject(field.getKey());
                if (schema == null) {
                    // A restricted signature must never expand via the downstream spelling recovery.
                    if (entry.lua().exclude().length > 0 || !List.of(entry.lua().arguments()).contains("*"))
                        throw LuaException.invalidArgument("Unsupported Lua field");
                    continue;
                }
                // Lua has one empty table literal for both objects and arrays.
                if (field.getValue() instanceof JsonObject object && object.size() == 0
                        && schema.has("type") && "array".equals(schema.get("type").getAsString())) {
                    field.setValue(new JsonArray());
                }
            }
            return dispatch.apply(name, fields);
        });
    }

    public JsonObject describe(Map<String, Object> arguments) {
        if (arguments.isEmpty()) {
            var directory = new JsonObject();
            directory.add("methods", ModJson.toTree(names()));
            directory.addProperty("convention", CONVENTION);
            return directory;
        }
        if (arguments.size() != 1 || !(arguments.get("name") instanceof String name)) {
            throw LuaException.invalidArgument("Expected an optional method name");
        }
        var entry = entries.stream().filter(item -> name.equals(item.meta().name())).findFirst()
                .orElseThrow(() -> LuaException.invalidArgument("Unavailable Lua method"));
        var result = entry.schema().deepCopy();
        result.addProperty("convention", name + "({ ... }) " + CONVENTION);
        var rule = restrictions.get(name);
        if (rule == null) {
            result.addProperty("skill", registry.readLuaToolSkill(name));
        } else {
            var input = result.getAsJsonObject("inputSchema");
            var required = input.getAsJsonArray("required");
            if (required != null && required.asList().stream().anyMatch(key -> rule.getExcluded().contains(key.getAsString())))
                throw LuaException.invalidArgument("Cannot exclude a required Lua argument");
            rule.getExcluded().forEach(input.getAsJsonObject("properties")::remove);
            result.addProperty("description", rule.getDescription());
            result.addProperty("skill", rule.getDescription());
        }
        return result;
    }
}
