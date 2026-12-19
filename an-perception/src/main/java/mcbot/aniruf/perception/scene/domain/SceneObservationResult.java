package mcbot.aniruf.perception.scene.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** A bounded observation without player identifiers, entity internals or raw block properties. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class SceneObservationResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long environmentTick;
    @InfoParam(ParamTag.POSITION)
    private final Cell belowFeet;
    @InfoParam(ParamTag.POSITION)
    private final Cell feet;
    @InfoParam(ParamTag.POSITION)
    private final Cell head;
    @InfoParam(ParamTag.POSITION)
    private final Cell overhead;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long nearbyTick;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean nearbyTruncated;
    @InfoParam(ParamTag.LIMITATION)
    private final Integer missingPositions;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long visionTick;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean entityLimitReached;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean entityRaysTruncated;
    @InfoParam(ParamTag.SUBJECT)
    private final List<Contact> entities;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean blockLimitReached;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean landmarkInspectionsTruncated;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Landmark> landmarks;

    @Data
    public static final class Cell {
        @InfoParam(ParamTag.STATUS)
        private final TerrainStatus status;
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.OXYGEN)
        private final Boolean air;
    }

    @Data
    public static final class Contact {
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.VISIBILITY)
        private final Visibility visibility;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long sampleTick;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(ParamTag.REFERENCE)
        private final String referenceId;
    }

    @Data
    public static final class Landmark {
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(ParamTag.REFERENCE)
        private final String referenceId;
    }
}
