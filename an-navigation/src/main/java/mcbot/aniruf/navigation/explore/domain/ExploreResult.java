package mcbot.aniruf.navigation.explore.domain;

import java.util.List;
import java.util.Set;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.terrain.domain.Sampling;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Directed connectivity from the initial pose, ordered by minimum number of transitions. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class ExploreResult extends AnirufResult {
    @InfoParam(ParamTag.LIMITATION)
    private final Sampling sampling;
    @InfoParam(ParamTag.STATUS)
    private final SearchStatus status;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer expanded;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final Set<Obstruction> blocked;
    @InfoParam(ParamTag.COLLECTION)
    private final List<ExploredPoint> visited;
}
