package mcbot.common.config.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.config.enums.ConfigApply;
import mcbot.common.config.enums.ConfigScope;

/** Integer setting. The key is stable across translations and presentation changes. */
@Data
public final class ConfigDefinition implements BasicResult {
    private final String key;
    private final String label;
    private final String description;
    private final String unit;
    private final Integer min;
    private final Integer max;
    private final Integer defaultValue;
    private final ConfigScope scope;
    private final ConfigApply apply;
    private final boolean editable;
}
