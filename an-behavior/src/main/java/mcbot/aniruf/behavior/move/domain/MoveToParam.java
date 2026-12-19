package mcbot.aniruf.behavior.move.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import mcbot.aniruf.behavior.move.enums.WalkDirection;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@Getter
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public final class MoveToParam extends AnirufParam {
    @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
    private final Double x;
    @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
    private final Double y;
    @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
    private final Double z;
    @InfoParam(ParamTag.EXPLORATION)
    private final Boolean explore;
    @InfoParam(ParamTag.RANGE)
    private final Double radius;
    @InfoParam(ParamTag.DIRECTION)
    private final WalkDirection direction;
    @InfoParam(ParamTag.DISTANCE)
    private final Double distance;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    private final String referenceId;
}
