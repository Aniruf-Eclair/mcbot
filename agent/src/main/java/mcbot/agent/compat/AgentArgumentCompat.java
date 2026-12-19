package mcbot.agent.compat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Maps positional {@code argN} keys to schema property names in declaration order. */
public final class AgentArgumentCompat {
    private static final Pattern POSITIONAL = Pattern.compile("(?i)^arg(\\d+)$");

    private AgentArgumentCompat() {}

    public static Map<String, Object> normalize(Map<String, Object> arguments, Map<String, Object> inputSchema) {
        if (arguments == null || arguments.isEmpty()) {
            return arguments == null ? Map.of() : arguments;
        }
        List<String> propertyNames = propertyNames(inputSchema);
        if (propertyNames.isEmpty()) {
            return arguments;
        }
        var propertySet = new java.util.HashSet<>(propertyNames);
        for (String key : arguments.keySet()) {
            if (propertySet.contains(key)) {
                return arguments;
            }
            Integer index = positionalIndex(key);
            if (index == null) {
                return arguments;
            }
        }
        var mapped = new LinkedHashMap<String, Object>();
        for (var entry : arguments.entrySet()) {
            int index = positionalIndex(entry.getKey());
            if (index >= 0 && index < propertyNames.size()) {
                mapped.put(propertyNames.get(index), entry.getValue());
            } else {
                mapped.put(entry.getKey(), entry.getValue());
            }
        }
        return Map.copyOf(mapped);
    }

    private static Integer positionalIndex(String key) {
        if (key == null) {
            return null;
        }
        var match = POSITIONAL.matcher(key);
        if (!match.matches()) {
            return null;
        }
        return Integer.parseInt(match.group(1));
    }

    @SuppressWarnings("unchecked")
    private static List<String> propertyNames(Map<String, Object> inputSchema) {
        if (inputSchema == null) {
            return List.of();
        }
        Object properties = inputSchema.get("properties");
        if (!(properties instanceof Map<?, ?> map) || map.isEmpty()) {
            return List.of();
        }
        var names = new ArrayList<String>(map.size());
        for (Object key : map.keySet()) {
            if (key instanceof String name) {
                names.add(name);
            }
        }
        return names;
    }
}