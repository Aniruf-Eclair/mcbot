package mcbot.common.information.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Vocabulary metadata for a namespaced concept. It contains no observed value. */
@Data
public final class InfoLabel implements BasicResult {
    private final String id;
    private final String englishName;
    private final String chineseName;
}
