package mcbot.common.contrib;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Shared loader for {@code META-INF/mcbot/tool-contributions.txt}; does not register tools. */
public final class ToolContributionIndex {
    public static final String RESOURCE = "META-INF/mcbot/tool-contributions.txt";

    public enum Group { SENSE, ACTION, TASK, CHAT, HOOK, INTERACTION, LUA, WORKSPACE }

    private record Position(Group group, int order) {}

    private static final List<Group> WORLD_ORDER = List.of(Group.values());
    private static final List<Group> CATALOG_ORDER = List.of(Group.SENSE, Group.ACTION, Group.TASK,
            Group.LUA, Group.CHAT, Group.HOOK, Group.INTERACTION, Group.WORKSPACE);

    private final Map<Group, List<Class<?>>> groups;

    private ToolContributionIndex(Map<Group, List<Class<?>>> groups) {
        this.groups = groups;
    }

    public static ToolContributionIndex load(ClassLoader loader) {
        var contributions = new EnumMap<Group, TreeMap<Integer, Class<?>>>(Group.class);
        var types = new HashMap<String, Position>();
        try {
            var indexes = loader.getResources(RESOURCE);
            while (indexes.hasMoreElements()) {
                var index = indexes.nextElement();
                try (var reader = new BufferedReader(new InputStreamReader(index.openStream(), StandardCharsets.UTF_8))) {
                    for (String line; (line = reader.readLine()) != null; ) {
                        var row = line.strip();
                        if (row.isEmpty() || row.startsWith("#")) continue;
                        var fields = row.split("\\s+");
                        if (fields.length != 3) throw new IllegalStateException("Invalid tool contribution: " + row);
                        var group = Group.valueOf(fields[0]);
                        int order = Integer.parseInt(fields[1]);
                        var name = fields[2];
                        var position = new Position(group, order);
                        var existing = types.putIfAbsent(name, position);
                        if (position.equals(existing)) continue;
                        if (existing != null) throw new IllegalStateException("Conflicting tool contribution: " + name);
                        var ordered = contributions.computeIfAbsent(group, ignored -> new TreeMap<>());
                        if (ordered.putIfAbsent(order, Class.forName(name, false, loader)) != null)
                            throw new IllegalStateException("Duplicate tool order in " + group + ": " + order);
                    }
                }
            }
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot read tool contributions", error);
        } catch (ClassNotFoundException error) {
            throw new IllegalStateException("Cannot load contributed tool " + error.getMessage(), error);
        }
        var groups = new EnumMap<Group, List<Class<?>>>(Group.class);
        contributions.forEach((group, classes) -> groups.put(group, List.copyOf(classes.values())));
        return new ToolContributionIndex(Map.copyOf(groups));
    }

    public List<List<Class<?>>> worldGroups() { return ordered(WORLD_ORDER); }

    public List<List<Class<?>>> catalogGroups() { return ordered(CATALOG_ORDER); }

    /** Preserve group identity independently of catalog order, exclusions and extra controllers. */
    public Map<Class<?>, Group> groupsByType() {
        var result = new HashMap<Class<?>, Group>();
        groups.forEach((group, types) -> types.forEach(type -> result.put(type, group)));
        return Map.copyOf(result);
    }

    public List<List<Class<?>>> worldGroupsExcluding(Group... excluded) {
        return ordered(WORLD_ORDER, Set.of(excluded));
    }

    public List<List<Class<?>>> catalogGroupsExcluding(Group... excluded) {
        return ordered(CATALOG_ORDER, Set.of(excluded));
    }

    public List<List<Class<?>>> groupsOnly(Group... included) {
        var result = new ArrayList<List<Class<?>>>();
        for (var group : included) {
            var classes = groups.get(group);
            if (classes != null) result.add(classes);
        }
        return List.copyOf(result);
    }

    private List<List<Class<?>>> ordered(List<Group> order) {
        return ordered(order, Set.of());
    }

    private List<List<Class<?>>> ordered(List<Group> order, Set<Group> excluded) {
        var result = new ArrayList<List<Class<?>>>();
        for (var group : order) {
            if (excluded.contains(group)) continue;
            var classes = groups.get(group);
            if (classes != null) result.add(classes);
        }
        return List.copyOf(result);
    }
}
