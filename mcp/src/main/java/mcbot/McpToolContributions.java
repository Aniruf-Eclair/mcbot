package mcbot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.ServiceLoader;
import java.util.function.Function;
import mcbot.common.contrib.ToolContributionIndex;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.registry.McpToolRegistry;

/** Loads the shared tool index and builds an MCP-only registry from contributed classes. */
public final class McpToolContributions {
    private final ClassLoader loader;
    private final ToolContributionIndex index;

    private McpToolContributions(ClassLoader loader, ToolContributionIndex index) {
        this.loader = loader;
        this.index = index;
    }

    public static McpToolContributions load(ClassLoader loader) {
        return new McpToolContributions(loader, ToolContributionIndex.load(loader));
    }

    /** Tool classes from the shared index, excluding {@link Group#LUA} (registered via {@code mod/lua}). */
    public List<List<Class<?>>> worldGroups() { return index.worldGroupsExcluding(Group.LUA); }

    public List<List<Class<?>>> catalogGroups() { return index.catalogGroupsExcluding(Group.LUA); }

    public McpToolRegistry catalogOnly() {
        return new McpToolRegistry(catalogGroups(), type -> null, null, bindings(type -> null),
                loader, index.groupsByType());
    }

    public McpToolRegistry worldRegistry(Function<Class<?>, Object> tools, McpToolRegistry.Invocation invocation,
                                         Function<Class<?>, Object> services) {
        return worldRegistry(tools, invocation, services, List.of());
    }

    /** Appends contributed tool class groups (e.g. LUA index rows from {@code mod/lua}). */
    public McpToolRegistry worldRegistry(Function<Class<?>, Object> tools, McpToolRegistry.Invocation invocation,
                                         Function<Class<?>, Object> services, List<List<Class<?>>> extraGroups) {
        var groups = new ArrayList<>(worldGroups());
        groups.addAll(extraGroups);
        return new McpToolRegistry(groups, tools, invocation, bindings(services), loader, index.groupsByType());
    }

    private McpToolRegistry.Bindings bindings(Function<Class<?>, Object> services) {
        var contributions = ServiceLoader.load(McpBindingProvider.class, loader).stream()
                .sorted(Comparator.comparing(provider -> provider.type().getName()))
                .map(provider -> provider.get().bindings(services)).toList();
        var extensions = contributions.stream().flatMap(binding -> binding.extensions().stream()).toList();
        var parameterTypes = new HashSet<Class<?>>();
        for (var extension : extensions) {
            if (!parameterTypes.add(extension.parameterType()))
                throw new IllegalStateException("Duplicate MCP binding for " + extension.parameterType().getName());
        }
        var patches = contributions.stream().flatMap(binding -> binding.schemaPatches().stream()).toList();
        return new McpToolRegistry.Bindings(extensions, patches);
    }
}