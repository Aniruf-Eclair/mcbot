package mcbot.common.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mcbot.common.config.domain.ConfigDefinition;
import mcbot.common.exception.CommonException;

/** A module declares a group once. Only registered keys and the server's own bounds govern edits. */
public final class ConfigRegistry {
    private final List<ConfigDefinition> definitions;
    private final Map<String, ConfigDefinition> byKey;

    public ConfigRegistry(List<ConfigDefinition> entries) {
        var index = new LinkedHashMap<String, ConfigDefinition>();
        for (var entry : entries) {
            if (entry == null || entry.getKey() == null || entry.getKey().isBlank()
                    || entry.getLabel() == null || entry.getLabel().isBlank()
                    || entry.getDescription() == null || entry.getUnit() == null
                    || entry.getScope() == null || entry.getApply() == null
                    || entry.getMin() == null || entry.getMax() == null
                    || index.putIfAbsent(entry.getKey(), entry) != null) {
                throw new CommonException("common.config.invalid_definition", "配置定义无效或键名重复。");
            }
            validate(entry, entry.getDefaultValue());
        }
        definitions = List.copyOf(index.values());
        byKey = Collections.unmodifiableMap(index);
    }

    public List<ConfigDefinition> definitions() {
        return definitions;
    }

    public ConfigSnapshot defaults() {
        return snapshot(Map.of());
    }

    /** Missing persisted keys inherit defaults without rewriting the source. */
    public ConfigSnapshot snapshot(Map<String, Integer> stored) {
        if (stored == null || !byKey.keySet().containsAll(stored.keySet()))
            throw new CommonException("common.config.unknown_key", "未知配置项。");
        var values = new LinkedHashMap<String, Integer>();
        for (var entry : definitions) {
            var value = stored.getOrDefault(entry.getKey(), entry.getDefaultValue());
            validate(entry, value);
            values.put(entry.getKey(), value);
        }
        return new ConfigSnapshot(definitions, Collections.unmodifiableMap(values));
    }

    public ConfigSnapshot edit(ConfigSnapshot original, Map<String, Integer> changes) {
        if (original == null || !definitions.equals(original.getDefinitions()) || changes == null)
            throw new CommonException("common.config.invalid_edit", "配置内容不完整或定义已更改。");
        var values = new LinkedHashMap<>(original.getValues());
        for (var change : changes.entrySet()) {
            var entry = byKey.get(change.getKey());
            if (entry == null || !entry.isEditable())
                throw new CommonException("common.config.not_editable", "配置项不存在或不可修改。");
            values.put(change.getKey(), change.getValue());
        }
        return snapshot(values);
    }

    private static void validate(ConfigDefinition entry, Integer value) {
        if (value == null || value < entry.getMin() || value > entry.getMax())
            throw new CommonException("common.config.out_of_range",
                    entry.getLabel() + "需在 " + entry.getMin() + " 至 " + entry.getMax() + " 之间。");
    }
}
