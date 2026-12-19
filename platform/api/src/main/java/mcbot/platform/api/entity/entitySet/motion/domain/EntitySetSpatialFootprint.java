package mcbot.platform.api.entity.entitySet.motion.domain;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Distinct block cells occupied by set members at the current sampling tick. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public class EntitySetSpatialFootprint {
    @InfoParam(ParamTag.QUANTITY)
    int distinctBlockCount;
    @InfoParam({ParamTag.SUBJECT, ParamTag.POSITION})
    @NonNull List<Coords> blocks;
    @InfoParam({ParamTag.AREA, ParamTag.STATUS})
    boolean confinedSingleBlock;
}