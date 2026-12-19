package mcbot.control.editor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import mcbot.common.config.ConfigRegistry;
import mcbot.common.config.ConfigSnapshot;
import mcbot.common.config.domain.ConfigDefinition;

/** Keeps partial input by stable key, independently of the currently visible search results. */
public final class ConfigDraft {
    private final ConfigSnapshot baseline;
    private final ConfigRegistry registry;
    private final Map<String, String> changes = new LinkedHashMap<>();

    public ConfigDraft(ConfigSnapshot baseline) {
        this.baseline = baseline;
        this.registry = new ConfigRegistry(baseline.getDefinitions());
    }

    public List<ConfigDefinition> search(String query) {
        String term = query.strip().toLowerCase(Locale.ROOT);
        if (term.isEmpty()) return registry.definitions();
        return registry.definitions().stream().filter(entry ->
                entry.getLabel().toLowerCase(Locale.ROOT).contains(term)
                        || entry.getKey().toLowerCase(Locale.ROOT).contains(term)
                        || entry.getDescription().toLowerCase(Locale.ROOT).contains(term)).toList();
    }

    public int current(ConfigDefinition entry) {
        return baseline.value(entry.getKey());
    }

    public String text(ConfigDefinition entry) {
        return changes.getOrDefault(entry.getKey(), Integer.toString(current(entry)));
    }

    public void edit(ConfigDefinition entry, String text) {
        if (!entry.isEditable()) return;
        if (Integer.toString(current(entry)).equals(text)) changes.remove(entry.getKey());
        else changes.put(entry.getKey(), text);
    }

    public int changeCount() {
        return changes.size();
    }

    public void cancel() {
        changes.clear();
    }

    public void defaults() {
        for (var entry : registry.definitions()) edit(entry, entry.getDefaultValue().toString());
    }

    public ConfigSnapshot snapshot() {
        var parsed = new LinkedHashMap<String, Integer>();
        for (var change : changes.entrySet()) {
            try {
                parsed.put(change.getKey(), Integer.valueOf(change.getValue().strip()));
            } catch (NumberFormatException invalid) {
                // The registry reports the offending label and valid range even for empty input.
                parsed.put(change.getKey(), null);
            }
        }
        return registry.edit(baseline, parsed);
    }
}
