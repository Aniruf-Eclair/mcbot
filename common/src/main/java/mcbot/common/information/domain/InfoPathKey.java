package mcbot.common.information.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Stable identity assigned by the declaration's source. */
@Data
public final class InfoPathKey implements BasicResult {
    private final String source;
    private final String pathId;
}
