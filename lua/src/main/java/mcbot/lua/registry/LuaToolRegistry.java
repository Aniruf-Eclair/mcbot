package mcbot.lua.registry;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.lua.api.annotation.LuaTool;
import mcbot.lua.exception.LuaException;
import mcbot.mcp.bind.InputRecords;
import mcbot.common.http.ReflectiveTool;
import mcbot.common.http.ReflectiveTool.Binder;
import mcbot.mcp.wire.ModJson;
import mcbot.mcp.annotation.Skill;
import mcbot.mcp.skill.SkillResources;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Lua-only tool registry; scans contributed classes for {@link LuaTool}. */
public final class LuaToolRegistry {
    @FunctionalInterface
    public interface Invocation {
        Object invoke(Entry entry, JsonObject args) throws IOException;
    }

    public record LuaVariant(Entry parent, LuaTool.Variant variant) {}

    public record Extension(Class<?> parameterType, Supplier<JsonObject> schema, Binder<Void> binder) {}

    public record SchemaPatch(Class<?> toolType, String method, Consumer<JsonObject> patch) {}

    public record Bindings(List<Extension> extensions, List<SchemaPatch> schemaPatches) {
        public static final Bindings NONE = new Bindings(List.of(), List.of());
    }

    public record ToolMeta(String name, String description, ToolThread thread, ToolGuard guard, Boolean trackFailure) {}

    public record Entry(ToolMeta meta, Object target, Method method, List<Binder<Void>> binders, JsonObject schema,
                 LuaTool lua, String skillRelative) {
        public Object invoke(JsonObject rawArgs, Map<String, Object> arguments) throws IOException {
            return ReflectiveTool.invoke(target, method, binders, rawArgs, null, arguments);
        }
    }

    private final ClassLoader skills;
    private final Invocation invocation;
    private final Bindings bindings;
    private final Map<String, Entry> luaTools = new LinkedHashMap<>();
    private final List<LuaVariant> luaVariants = new ArrayList<>();

    public LuaToolRegistry(List<List<Class<?>>> groups, Function<Class<?>, Object> resolveTarget,
                    Invocation invocation, Bindings bindings) {
        this(groups, resolveTarget, invocation, bindings, LuaToolRegistry.class.getClassLoader());
    }

    public LuaToolRegistry(List<List<Class<?>>> groups, Function<Class<?>, Object> resolveTarget,
                    Invocation invocation, Bindings bindings, ClassLoader skills) {
        this.skills = skills;
        this.invocation = invocation;
        this.bindings = bindings;
        for (var group : groups) registerGroup(group, resolveTarget);
    }

    private void registerGroup(List<Class<?>> types, Function<Class<?>, Object> resolveTarget) {
        var beans = new LinkedHashMap<Class<?>, Object>();
        var methods = new ArrayList<Method>();
        for (Class<?> type : types) {
            Object target = resolveTarget.apply(type);
            if (target == null && invocation != null) continue;
            beans.put(type, target);
            methods.addAll(Arrays.asList(type.getDeclaredMethods()));
        }
        methods.sort(Comparator.comparing(method -> ReflectiveTool.snakeCase(method.getName())));
        for (Method method : methods) {
            LuaTool lua = method.getAnnotation(LuaTool.class);
            if (lua == null) continue;
            Class<?> type = method.getDeclaringClass();
            Object bean = beans.get(type);
            String name = ReflectiveTool.snakeCase(method.getName());
            method.setAccessible(true);
            LuaTool.Group luaGroup = type.getAnnotation(LuaTool.Group.class);
            ToolGuard defaultGuard = luaGroup != null ? luaGroup.guard() : ToolGuard.COMPANION;
            ToolGuard guard = lua.guard() == ToolGuard.INHERIT ? defaultGuard : lua.guard();
            ToolThread defaultThread = luaGroup != null ? luaGroup.thread() : ToolThread.TICK;
            ToolThread thread = defaultThread;
            boolean groupFailure = luaGroup != null && luaGroup.trackFailure();
            boolean trackFailure = groupFailure;
            Skill skill = method.getAnnotation(Skill.class);
            String description = SkillResources.resolveCatalogDescription(skills, method, skill, lua.description());
            String skillRelative = skill != null ? SkillResources.relativePath(skill, method) : null;
            ToolMeta meta = new ToolMeta(name, description, thread, guard, trackFailure);
            JsonObject toolDef = new JsonObject();
            toolDef.addProperty("name", name);
            toolDef.addProperty("description", meta.description());
            var inputSchema = methodSchema(method);
            toolDef.add("inputSchema", inputSchema);
            if (thread != ToolThread.TICK && !(thread == ToolThread.WORKER && guard == ToolGuard.NONE))
                throw new IllegalStateException("Guarded Lua tools must run on the tick: " + name);
            var methodBinders = InputRecords.INPUTS.binders(method, this::hostBinder);
            var definition = luaDefinition(toolDef, lua);
            var entry = new Entry(meta, bean, method, methodBinders, definition, lua, skillRelative);
            if (luaTools.putIfAbsent(name, entry) != null)
                throw new IllegalStateException("Duplicate Lua tool: " + name);
            registerLuaVariants(entry, lua);
        }
    }

    private void registerLuaVariants(Entry entry, LuaTool lua) {
        var type = lua.variants();
        if (type == LuaTool.Variants.class) return;
        try {
            var constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            var provider = constructor.newInstance();
            var schema = entry.schema().getAsJsonObject("inputSchema");
            for (var variant : provider.variants(schema.deepCopy())) luaVariants.add(new LuaVariant(entry, variant));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Unable to load Lua variants for " + entry.meta().name(), error);
        }
    }

    private static JsonObject luaDefinition(JsonObject tool, LuaTool lua) {
        var definition = tool.deepCopy();
        var input = definition.getAsJsonObject("inputSchema");
        var allowed = List.of(lua.arguments());
        var excluded = List.of(lua.exclude());
        var properties = input.getAsJsonObject("properties");
        properties.entrySet().removeIf(field -> excluded.contains(field.getKey())
                || (!allowed.contains("*") && !allowed.contains(field.getKey())));
        var required = input.getAsJsonArray("required");
        if (required != null) {
            for (var field : required) {
                if (!properties.has(field.getAsString()))
                    throw new IllegalStateException("Lua cannot hide required parameter " + field.getAsString());
            }
        }
        return definition;
    }

    public List<Entry> luaEntries() { return List.copyOf(luaTools.values()); }

    public List<LuaVariant> luaVariants() { return List.copyOf(luaVariants); }

    public String readLuaToolSkill(String name) {
        var entry = luaTools.get(name);
        if (entry == null) throw LuaException.invalidArgument("Unknown Lua method: " + name);
        if (entry.skillRelative() != null)
            return SkillResources.loadMarkdown(skills, entry.skillRelative());
        return entry.meta().description();
    }

    public String readSkill(String name) {
        return readLuaToolSkill(name);
    }

    public Object callLuaTool(String name, JsonObject args) {
        return callTool(requireLuaTool(name, args), args);
    }

    public void validateLuaToolArguments(String name, JsonObject args) {
        validateArguments(requireLuaTool(name, args), args);
    }

    private static void validateArguments(Entry entry, JsonObject args) {
        var arguments = ModJson.toMap(args);
        ReflectiveTool.validate(entry.binders(), args, null, arguments);
    }

    private Entry requireLuaTool(String name, JsonObject args) {
        var entry = luaTools.get(name);
        if (entry == null) throw LuaException.invalidArgument("Unknown Lua method: " + name);
        var properties = entry.schema().getAsJsonObject("inputSchema").getAsJsonObject("properties");
        for (var field : args.keySet()) {
            if (!properties.has(field))
                throw LuaException.invalidArgument("Unsupported Lua argument for " + name + ": " + field);
        }
        return entry;
    }

    private Object callTool(Entry entry, JsonObject args) {
        try {
            return invokeGuarded(entry, args);
        } catch (IOException io) {
            throw new UncheckedIOException(io);
        }
    }

    public Object invokeGuarded(Entry entry, JsonObject args) throws IOException {
        if (invocation == null) throw new IllegalStateException("Lua tool invocation is not configured: " + entry.meta().name());
        return invocation.invoke(entry, args);
    }

    private Binder<Void> hostBinder(Parameter parameter) {
        for (var extension : bindings.extensions()) {
            if (parameter.getType() == extension.parameterType()) return extension.binder();
        }
        return null;
    }

    private JsonObject methodSchema(Method method) {
        for (Parameter parameter : method.getParameters()) {
            for (var extension : bindings.extensions()) {
                if (parameter.getType() == extension.parameterType()) return extension.schema().get();
            }
        }
        var schema = InputRecords.INPUTS.methodSchema(method, parameter -> false);
        for (var patch : bindings.schemaPatches()) {
            if (method.getDeclaringClass() == patch.toolType() && method.getName().equals(patch.method()))
                patch.patch().accept(schema);
        }
        return schema;
    }
}
