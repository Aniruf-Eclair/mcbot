package mcbot.common.config;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.common.config.domain.ConfigDefinition;
import mcbot.common.config.enums.ConfigApply;
import mcbot.common.config.enums.ConfigScope;
import mcbot.common.exception.CommonException;
import org.junit.Test;

public class ConfigRegistryTest {
    private final ConfigDefinition writable = definition("test.z", 25, true);
    private final ConfigDefinition fixed = definition("test.a", 75, false);

    private static ConfigDefinition definition(String key, int initial, boolean editable) {
        return new ConfigDefinition(key, "比例", "测试配置", "%", 1, 100, initial,
                ConfigScope.INSTANCE, ConfigApply.NEXT_QUERY, editable);
    }

    @Test public void snapshotsPreserveOrderApplyDefaultsAndDoNotAliasCallers() {
        var declarations = new ArrayList<>(List.of(writable, fixed));
        var registry = new ConfigRegistry(declarations);
        declarations.clear();
        var source = new HashMap<>(Map.of("test.a", 50));
        var old = registry.snapshot(source);
        source.clear();
        assertEquals(List.of(writable, fixed), old.getDefinitions());
        assertEquals(List.of("test.z", "test.a"), List.copyOf(old.getValues().keySet()));
        assertEquals(Map.of("test.z", 25, "test.a", 50), old.getValues());
        var updated = registry.edit(old, Map.of("test.z", 100));
        assertEquals(100, updated.value("test.z"));
        assertEquals(50, updated.value("test.a"));
        assertEquals(25, old.value("test.z"));
        assertEquals(75, registry.defaults().value("test.a"));
        assertThrows(UnsupportedOperationException.class, () -> updated.getDefinitions().clear());
        assertThrows(UnsupportedOperationException.class, () -> updated.getValues().clear());
    }

    @Test public void rejectsInvalidDefinitionsAndUnauthorizedOrInvalidValues() {
        assertThrows(CommonException.class, () -> new ConfigRegistry(List.of(writable, writable)));
        assertThrows(CommonException.class, () -> new ConfigRegistry(List.of(definition("bad", -1, true))));
        var registry = new ConfigRegistry(List.of(writable, fixed));
        var defaults = registry.defaults();
        assertThrows(CommonException.class, () -> defaults.value("missing"));
        assertThrows(CommonException.class, () -> registry.snapshot(Map.of("missing", 3)));
        assertThrows(CommonException.class, () -> registry.snapshot(Map.of("test.z", 0)));
        assertThrows(CommonException.class, () -> registry.edit(defaults, Map.of("test.z", 101)));
        assertThrows(CommonException.class, () -> registry.edit(defaults, Map.of("test.a", 2)));
        assertThrows(CommonException.class, () -> registry.edit(defaults, Map.of("missing", 2)));
        var forged = new ConfigRegistry(List.of(definition("test.a", 1, true))).defaults();
        assertThrows(CommonException.class, () -> registry.edit(forged, Map.of("test.a", 2)));
    }
}
