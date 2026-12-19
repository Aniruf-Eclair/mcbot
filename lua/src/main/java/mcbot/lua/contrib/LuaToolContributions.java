package mcbot.lua.contrib;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.ServiceLoader;
import java.util.function.Function;
import mcbot.common.contrib.ToolContributionIndex;
import mcbot.lua.LuaBindingProvider;
import mcbot.lua.registry.LuaToolRegistry;

/** Loads the shared tool index and builds a Lua-only registry from contributed classes. */
public final class LuaToolContributions {
    private final ClassLoader loader;
    private final ToolContributionIndex index;

    private LuaToolContributions(ClassLoader loader, ToolContributionIndex index) {
        this.loader = loader;
        this.index = index;
    }

    public static LuaToolContributions load(ClassLoader loader) {
        return new LuaToolContributions(loader, ToolContributionIndex.load(loader));
    }

    public List<List<Class<?>>> worldGroups() { return index.worldGroups(); }

    public List<List<Class<?>>> catalogGroups() { return index.catalogGroups(); }

    /** Metadata only. Workspace controllers and the ability to invoke a target are intentionally absent. */
    public LuaToolRegistry methodCatalog() {
        return new LuaToolRegistry(index.groupsOnly(ToolContributionIndex.Group.LUA),
                type -> null, null, bindings(type -> null), loader);
    }

    public LuaToolRegistry catalogRegistry(Function<Class<?>, Object> services) {
        return worldRegistry(type -> null, null, services);
    }

    public LuaToolRegistry worldRegistry(Function<Class<?>, Object> tools, LuaToolRegistry.Invocation invocation,
                                         Function<Class<?>, Object> services) {
        return new LuaToolRegistry(worldGroups(), tools, invocation, bindings(services), loader);
    }

    private LuaToolRegistry.Bindings bindings(Function<Class<?>, Object> services) {
        var contributions = ServiceLoader.load(LuaBindingProvider.class, loader).stream()
                .sorted(Comparator.comparing(provider -> provider.type().getName()))
                .map(provider -> provider.get().bindings(services)).toList();
        var extensions = contributions.stream().flatMap(binding -> binding.extensions().stream()).toList();
        var parameterTypes = new HashSet<Class<?>>();
        for (var extension : extensions) {
            if (!parameterTypes.add(extension.parameterType()))
                throw new IllegalStateException("Duplicate Lua binding for " + extension.parameterType().getName());
        }
        var patches = contributions.stream().flatMap(binding -> binding.schemaPatches().stream()).toList();
        return new LuaToolRegistry.Bindings(extensions, patches);
    }
}