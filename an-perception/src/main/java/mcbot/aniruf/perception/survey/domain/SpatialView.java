package mcbot.aniruf.perception.survey.domain;

import java.util.List;
import lombok.Data;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** One observation time. Only confirmed central contacts may refer to a precise visual observation. */
@Data
public final class SpatialView {
    @InfoParam(value = ParamTag.SAMPLE_TICK, unit = InfoUnit.TICK)
    private final Long sampleTick;
    @InfoEntity({MethodTag.ENTITY, MethodTag.MOVEMENT})
    @InfoParam(ParamTag.EVIDENCE)
    private final List<Motion> motion;
    @InfoEntity(MethodTag.VISION)
    @InfoParam(ParamTag.EVIDENCE)
    private final List<Impression> peripheral;
    @InfoEntity(MethodTag.CONTACT)
    @InfoParam(ParamTag.EVIDENCE)
    private final List<Impression> intuition;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean partial;

    @Data
    public static final class Motion {
        @InfoParam(ParamTag.REFERENCE)
        private final String referenceId;
        @InfoParam(value = ParamTag.VELOCITY, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK_PER_TICK)
        private final VecCoords velocity;
        @InfoParam({ParamTag.THREAT, ParamTag.TARGET})
        private final Boolean targetingObserver;
        @InfoEntity(MethodTag.PLAYER)
        @InfoParam(ParamTag.STATUS)
        private final String activity;
    }

    @Data
    public static final class Impression {
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(ParamTag.DISTANCE)
        private final String range;
        @InfoParam(ParamTag.CONFIDENCE)
        private final String strength;
        @InfoParam(ParamTag.TREND)
        private final Boolean approaching;
    }
}
