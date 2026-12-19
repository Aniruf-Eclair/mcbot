package mcbot.common.result.append.domain;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.basic.BasicParam;
import mcbot.common.basic.BasicResult;
import mcbot.common.result.append.enums.AppendPosition;

/** One event relative to its direct subject. The producer supplies its identity and presentation rules. */
@Data
@RequiredArgsConstructor
@AllArgsConstructor
public final class ResultAppend implements BasicParam {
    private final BasicResult result;
    private final String source;
    private final String id;
    private final AppendPosition position;
    private final Integer priority;
    private final boolean filterable;
    private final boolean sortable;
    /** Required only for AT_FIELD. Omit this last constructor argument for BEFORE and AFTER. */
    @Setter(AccessLevel.NONE)
    private Integer fieldIndex;
}
