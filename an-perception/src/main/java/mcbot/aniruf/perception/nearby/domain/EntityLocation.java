package mcbot.aniruf.perception.nearby.domain;

import lombok.Data;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** World-space bounding-box center from the spatial lookup and its distance from the observer. */
@Data
public final class EntityLocation {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final EntityRef entity;
    @InfoParam(value = {ParamTag.POSITION, ParamTag.BOUNDING_BOX_CENTER}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    private final VecCoords position;
    @InfoParam(ParamTag.DISTANCE)
    private final Double distance;
}
