package mcbot.common.config;

import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import mcbot.common.basic.BasicResult;
import mcbot.common.config.domain.ConfigDefinition;
import mcbot.common.exception.CommonException;

/** Produced by ConfigRegistry with a complete, immutable set of values in declaration order. */
@Data
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class ConfigSnapshot implements BasicResult {
    private final List<ConfigDefinition> definitions;
    private final Map<String, Integer> values;

    public int value(String key) {
        Integer value = values.get(key);
        if (value == null) throw new CommonException("common.config.unknown_key", "未知配置项。");
        return value;
    }
}
