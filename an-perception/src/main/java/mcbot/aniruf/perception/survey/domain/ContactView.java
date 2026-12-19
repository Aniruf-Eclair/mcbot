package mcbot.aniruf.perception.survey.domain;

import java.util.List;
import java.util.Map;
import lombok.Data;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.threat.domain.ThreatResult;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.entitySet.motion.domain.EntitySetMotionKind;

/** Section-specific projections. Group and item samples do not grant a visual reference. */
public final class ContactView {
    private ContactView() {}

    @Data
    public static final class Drops {
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long sampleTick;
        @InfoParam(ParamTag.COLLECTION)
        private final List<Drop> items;
        @InfoParam(ParamTag.TRUNCATED)
        private final boolean truncated;
        @InfoParam(ParamTag.LIMITATION)
        private final Integer missingPositions;
    }

    @Data
    public static final class Drop {
        @InfoParam(ParamTag.TYPE)
        private final String itemId;
        @InfoParam(ParamTag.QUANTITY)
        private final Integer count;
        @InfoParam(value = ParamTag.POSITION, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
        private final VecCoords position;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
    }

    @Data
    public static final class Groups {
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final List<Long> sampleTicks;
        @InfoParam(ParamTag.COLLECTION)
        private final List<Group> clusters;
        @InfoParam(ParamTag.TRUNCATED)
        private final boolean truncated;
        @InfoParam(ParamTag.LIMITATION)
        private final Integer missingPositions;
        @InfoParam(ParamTag.QUANTITY)
        private final Integer unassigned;
    }

    @Data
    public static final class Group {
        @InfoParam(ParamTag.QUANTITY)
        private final Integer count;
        @InfoParam(ParamTag.TYPE)
        private final Map<String, Integer> typeCounts;
        @InfoParam(value = ParamTag.POSITION, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
        private final VecCoords center;
        @InfoParam(ParamTag.RANGE)
        private final Double radius;
        @InfoParam(value = ParamTag.DIRECTION, frame = InfoFrame.WORLD)
        private final VecCoords direction;
        @InfoParam(ParamTag.CATEGORY)
        private final List<EntitySetMotionKind> patterns;
    }

    @Data
    public static final class Threats {
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long sampleTick;
        @InfoParam(ParamTag.COLLECTION)
        private final List<Threat> observed;
        @InfoParam(ParamTag.UNKNOWN)
        private final Integer unknown;
        @InfoParam(ParamTag.TRUNCATED)
        private final boolean truncated;
    }

    @Data
    public static final class Threat {
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.REFERENCE)
        private final String referenceId;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(ParamTag.THREAT)
        private final Boolean hostileToObserver;
        @InfoParam(ParamTag.TARGET)
        private final Boolean targetingObserver;
        @InfoParam(ParamTag.THREAT)
        private final ThreatResult.Assessment assessment;
        @InfoParam(ParamTag.THREAT)
        private final ThreatObservationMode observationMode;
        @InfoParam(ParamTag.POSITION)
        private final VecCoords deltaFromEye;
        @InfoParam(ParamTag.VELOCITY)
        private final VecCoords measuredVelocity;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long velocitySampleClientTick;
    }
}
