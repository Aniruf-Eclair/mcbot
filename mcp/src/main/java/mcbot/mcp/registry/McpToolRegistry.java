package mcbot.mcp.registry;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.result.append.ResultAppendScope;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.annotation.McpTool;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.bind.InputRecords;
import mcbot.common.http.ReflectiveTool;
import mcbot.common.http.ReflectiveTool.Binder;
import mcbot.mcp.compat.McpNameCompatibility;
import mcbot.mcp.wire.ModJson;

/** Convention-over-configuration MCP registry: method camelCase name → snake_case MCP tool name. */
public final class McpToolRegistry {
    // A host-only slot. Argument validation has no invocation scope to bind.
    private static final Binder<Void> APPEND_SCOPE = (args, context, arguments) -> null;

    @FunctionalInterface
    public interface Invocation {
        Object invoke(Entry entry, JsonObject args) throws IOException;
    }

    /** Opt in to a per-invocation target. The registered controller remains unbound. */
    public interface PlayerScoped {
        @InfoMethod({MethodTag.PLAYER, MethodTag.COMMUNICATION})
        PlayerScoped forPlayer(@InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) UUID player);
    }

    public record Extension(Class<?> parameterType, Supplier<JsonObject> schema, Binder<Void> binder) {}

    public record SchemaPatch(Class<?> toolType, String method, Consumer<JsonObject> patch) {}

    public record Bindings(List<Extension> extensions, List<SchemaPatch> schemaPatches) {
        public static final Bindings NONE = new Bindings(List.of(), List.of());
    }

    public record ToolMeta(String name, String description, ToolThread thread, ToolGuard guard,
                    Boolean trackFailure, McpTool.ResultFormat resultFormat) {}

    public record Entry(ToolMeta meta, Object target, Method method, List<Binder<Void>> binders, JsonObject schema) {
        @InfoMethod({MethodTag.PLAYER, MethodTag.COMMUNICATION})
        public Entry forPlayer(@InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) UUID player) {
            return player != null && target instanceof PlayerScoped scoped
                    ? new Entry(meta, scoped.forPlayer(player), method, binders, schema) : this;
        }

        public boolean needsAppendScope() {
            return binders.contains(APPEND_SCOPE);
        }

        /** Bind only this call. The published entry and its schema remain shared and unchanged. */
        public Entry withAppendScope(ResultAppendScope scope) {
            if (!needsAppendScope()) return this;
            if (scope == null) throw McpException.invalidState("Missing result attachment scope");
            var bound = new ArrayList<>(binders);
            Collections.replaceAll(bound, APPEND_SCOPE, (args, context, arguments) -> scope);
            return new Entry(meta, target, method, List.copyOf(bound), schema);
        }

        public Object invoke(JsonObject rawArgs, Map<String, Object> arguments) throws IOException {
            if (needsAppendScope()) throw McpException.invalidState("Missing result attachment scope");
            return ReflectiveTool.invoke(target, method, binders, rawArgs, null, arguments);
        }
    }

    private final ClassLoader skills;
    private final Invocation invocation;
    private final Bindings bindings;
    private final Map<String, Entry> tools = new LinkedHashMap<>();
    private final List<Entry> external = new ArrayList<>();
    private final Map<String, ToolDefinition> definitions = new LinkedHashMap<>();
    private final EnumSet<ToolCapability> capabilities = EnumSet.noneOf(ToolCapability.class);
    private final com.google.gson.JsonArray catalog = new com.google.gson.JsonArray();

    public McpToolRegistry(List<List<Class<?>>> groups, Function<Class<?>, Object> resolveTarget,
                    Invocation invocation, Bindings bindings) {
        this(groups, resolveTarget, invocation, bindings, McpToolRegistry.class.getClassLoader());
    }

    public McpToolRegistry(List<List<Class<?>>> groups, Function<Class<?>, Object> resolveTarget,
                    Invocation invocation, Bindings bindings, ClassLoader skills) {
        this(groups, resolveTarget, invocation, bindings, skills, Map.of());
    }

    public McpToolRegistry(List<List<Class<?>>> groups, Function<Class<?>, Object> resolveTarget,
                    Invocation invocation, Bindings bindings, ClassLoader skills, Map<Class<?>, Group> contributions) {
        this.skills = skills;
        this.invocation = invocation;
        this.bindings = bindings;
        for (var group : groups) registerGroup(group, resolveTarget, contributions);
    }

    private void registerGroup(List<Class<?>> types, Function<Class<?>, Object> resolveTarget,
                               Map<Class<?>, Group> contributions) {
        var beans = new LinkedHashMap<Class<?>, Object>();
        var methods = new ArrayList<Method>();
        for (Class<?> type : types) {
            Object target = resolveTarget.apply(type);
            // Offline catalogOnly has no invocation. A live world may intentionally omit a module.
            if (target == null && invocation != null) continue;
            beans.put(type, target);
            methods.addAll(Arrays.asList(type.getDeclaredMethods()));
        }
        methods.sort(Comparator.comparing(method -> ReflectiveTool.snakeCase(method.getName())));
        for (Method method : methods) {
            Class<?> type = method.getDeclaringClass();
            Object bean = beans.get(type);
            McpTool.Group group = type.getAnnotation(McpTool.Group.class);
            McpTool ann = method.getAnnotation(McpTool.class);
            if (ann == null) continue;
            String name = ReflectiveTool.snakeCase(method.getName());
            method.setAccessible(true);
            ToolGuard defaultGuard = group != null ? group.guard() : ToolGuard.COMPANION;
            ToolGuard declaredGuard = ann.guard();
            ToolGuard guard = declaredGuard == ToolGuard.INHERIT ? defaultGuard : declaredGuard;
            ToolThread defaultThread = group != null ? group.thread() : ToolThread.TICK;
            ToolThread thread = ann.thread() != ToolThread.INHERIT ? ann.thread() : defaultThread;
            boolean groupFailure = group != null && group.trackFailure();
            boolean trackFailure = !ann.skipFailure() && (ann.trackFailure() || groupFailure);
            var inputSchema = methodSchema(method);
            var definition = ToolMetadata.describe(name, method, ann, contributions.get(type), skills, inputSchema);
            ToolMeta meta = new ToolMeta(name, definition.getDescription(), thread, guard, trackFailure, ann.resultFormat());

            JsonObject toolDef = new JsonObject();
            toolDef.addProperty("name", name);
            toolDef.addProperty("description", meta.description());
            toolDef.add("inputSchema", inputSchema);
            ToolMetadata.addSkills(toolDef, definition);
            var methodBinders = InputRecords.INPUTS.binders(method, this::hostBinder);
            var entry = new Entry(meta, bean, method, methodBinders, toolDef);
            registerTool(entry, definition, group != null && group.inProcessOnly());
        }
    }

    private void registerTool(Entry entry, ToolDefinition definition, boolean inProcessOnly) {
        String name = entry.meta().name();
        if (tools.putIfAbsent(name, entry) != null) throw new IllegalStateException("Duplicate @McpTool: " + name);
        var capability = definition.getCapability();
        if (capability != ToolCapability.NONE && !capabilities.add(capability))
            throw McpException.invalidState("Duplicate tool capability: " + capability);
        definitions.put(name, definition);
        if (!inProcessOnly) {
            external.add(entry);
            catalog.add(entry.schema().deepCopy());
        }
    }

    public com.google.gson.JsonArray catalog() { return catalog.deepCopy(); }

    public Map<String, ToolDefinition> worldDefinitions() {
        if (invocation == null) throw McpException.invalidState("Cannot publish an offline tool catalog");
        return Collections.unmodifiableMap(definitions);
    }

    public Entry find(String name) {
        return tools.get(name);
    }

    public List<Entry> entries() { return List.copyOf(tools.values()); }

    public Entry resolveMcpCall(String written) {
        // The external dispatcher can only resolve the same entries it publishes via tools/list.
        return resolveMcpCall(written, external);
    }

    public Entry resolveMcpCall(String written, List<Entry> candidates) {
        if (written == null || written.length() > 128) return null;
        // Resolve against the complete registry first. Hiding a tool must never make an
        // ambiguous spelling uniquely identify a different, permitted target.
        var resolved = McpNameCompatibility.tools(written.strip(), tools.values(), entry -> entry.meta().name()).unique();
        return resolved != null && candidates.stream().anyMatch(entry -> entry == resolved) ? resolved : null;
    }

    public void validateToolArguments(String name, JsonObject args) {
        var entry = tools.get(name);
        if (entry == null) throw McpException.invalidArgument("Unknown tool: " + name);
        validateArguments(entry, args);
    }

    private static void validateArguments(Entry entry, JsonObject args) {
        var arguments = ModJson.toMap(args);
        ReflectiveTool.validate(entry.binders(), args, null, arguments);
    }

    Object callTickTool(String name, JsonObject args) {
        Entry entry = tools.get(name);
        if (entry == null) throw McpException.invalidArgument("Unknown tool");
        return callTickTool(entry, args);
    }

    private Object callTickTool(Entry entry, JsonObject args) {
        try {
            return invokeGuarded(entry, args);
        } catch (IOException io) {
            throw new UncheckedIOException(io);
        }
    }

    public Object invokeGuarded(Entry entry, JsonObject args) throws IOException {
        return invocation.invoke(entry, args);
    }

    private Binder<Void> hostBinder(Parameter parameter) {
        if (parameter.getType() == ResultAppendScope.class) return APPEND_SCOPE;
        for (var extension : bindings.extensions()) {
            if (parameter.getType() == extension.parameterType()) return extension.binder();
        }
        return null;
    }

    private JsonObject methodSchema(Method method) {
        for (Parameter parameter : method.getParameters()) {
            if (parameter.getType() == ResultAppendScope.class) continue;
            for (var extension : bindings.extensions()) {
                if (parameter.getType() == extension.parameterType()) return extension.schema().get();
            }
        }
        var schema = InputRecords.INPUTS.methodSchema(method, parameter -> parameter.getType() == ResultAppendScope.class);
        for (var patch : bindings.schemaPatches()) {
            if (method.getDeclaringClass() == patch.toolType() && method.getName().equals(patch.method()))
                patch.patch().accept(schema);
        }
        return schema;
    }
}
