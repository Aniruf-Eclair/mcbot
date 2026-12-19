package mcbot.aniruf.perception.group.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Final groups. Truncation and missing positions cover the whole window. Unassigned counts final untracked entities. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class GroupResult extends AnirufResult {
    @InfoParam(ParamTag.COLLECTION)
    private final List<Long> sampleTicks;
    @InfoParam(ParamTag.GROUP)
    private final List<GroupView> groups;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean truncated;
    @InfoParam(ParamTag.LIMITATION)
    private final Integer missingPositions;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer unassigned;
}
