package mcbot.aniruf.perception.survey.domain;

import java.util.List;
import java.util.Map;
import lombok.Data;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.aniruf.perception.survey.enums.LandmarkKind;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Sparse first-hit sight lines. A missing distance is unknown, never evidence of empty space. */
@Data
public final class SurroundingsView {
    @InfoParam(ParamTag.LIMITATION)
    private final boolean sampleOnly;
    @InfoParam(ParamTag.STATUS)
    private final boolean turned;
    @InfoParam(value = ParamTag.RANGE, unit = InfoUnit.DEGREE)
    private final Integer frontHorizontalDegrees;
    @InfoParam(value = ParamTag.RANGE, unit = InfoUnit.DEGREE)
    private final Integer frontVerticalDegrees;
    @InfoParam({ParamTag.UNKNOWN, ParamTag.QUANTITY})
    private final Integer unknownRays;
    @InfoEntity(MethodTag.TERRAIN)
    @InfoParam({ParamTag.DIRECTION, ParamTag.EVIDENCE})
    private final Map<RelativeDirection, SightLines> sightDistance;
    @InfoEntity({MethodTag.BLOCK, MethodTag.STRUCTURE})
    @InfoParam(ParamTag.SUMMARY)
    private final List<Landmark> landmarks;

    @Data
    public static final class SightLines {
        @InfoParam(value = ParamTag.DISTANCE, unit = InfoUnit.BLOCK)
        private final Double level;
        @InfoParam(value = ParamTag.DISTANCE, unit = InfoUnit.BLOCK)
        private final Double up;
        @InfoParam(value = ParamTag.DISTANCE, unit = InfoUnit.BLOCK)
        private final Double down;
    }

    @Data
    public static final class Landmark {
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(value = ParamTag.DISTANCE, unit = InfoUnit.BLOCK)
        private final Double distance;
        @InfoParam(ParamTag.QUANTITY)
        private final Integer sampledBlocks;
        @InfoParam(ParamTag.CATEGORY)
        private final LandmarkKind kind;
        @InfoParam({ParamTag.EVIDENCE, ParamTag.TYPE})
        private final String leavesAbove;
    }
}
