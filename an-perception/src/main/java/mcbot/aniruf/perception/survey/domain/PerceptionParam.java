package mcbot.aniruf.perception.survey.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@EqualsAndHashCode(callSuper = true)
public final class PerceptionParam extends AnirufParam {
    @InfoParam(ParamTag.CATEGORY)
    private final List<PerceptionSection> sections;
    @InfoParam(ParamTag.RANGE)
    private final Double radius;
    @InfoParam(ParamTag.DIRECTION)
    private final SurveyDirection direction;
    @InfoParam(ParamTag.POSITION)
    private final Double x;
    @InfoParam(ParamTag.POSITION)
    private final Double y;
    @InfoParam(ParamTag.POSITION)
    private final Double z;
}