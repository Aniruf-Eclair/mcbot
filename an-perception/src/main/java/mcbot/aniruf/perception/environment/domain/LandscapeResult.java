package mcbot.aniruf.perception.environment.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.environment.domain.ClimateResult;

/** A sparse view, never a statement about walkability, room connectivity or block ownership. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class LandscapeResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long endTick;
    @InfoEntity(MethodTag.WEATHER)
    @InfoParam(ParamTag.EVIDENCE)
    private final ClimateResult climate;
    @InfoParam(ParamTag.LIMITATION)
    private final boolean sampleOnly;
    @InfoParam({ParamTag.UNKNOWN, ParamTag.QUANTITY})
    private final Integer unknownRays;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean truncated;
    @InfoEntity(MethodTag.TERRAIN)
    @InfoParam(ParamTag.SUMMARY)
    private final Surface surface;
    @InfoEntity(MethodTag.TERRAIN)
    @InfoParam(ParamTag.SUMMARY)
    private final List<Opening> openings;
    @InfoParam(ParamTag.EVIDENCE)
    private final List<Fork> possibleForks;
    @InfoEntity(MethodTag.STRUCTURE)
    @InfoParam(ParamTag.COLLECTION)
    private final List<Feature> features;

    /** Top faces from separate columns, including slabs. A single sample cannot establish flatness. */
    @Data
    public static final class Surface {
        @InfoParam(ParamTag.QUANTITY)
        private final Integer columns;
        @InfoParam(ParamTag.POSITION)
        private final Double minY;
        @InfoParam(ParamTag.POSITION)
        private final Double maxY;
        @InfoParam(value = ParamTag.DELTA, unit = InfoUnit.BLOCK)
        private final Double relief;
        @InfoParam(ParamTag.STATUS)
        private final Boolean levelWithinHalfBlock;
        @InfoParam(ParamTag.POSITION)
        private final Coords lowPoint;
    }

    /** Relative degrees, positive to the right. Upper and lower hits bound only the sampled rays. */
    @Data
    public static final class Opening {
        @InfoParam(value = ParamTag.DIRECTION, unit = InfoUnit.DEGREE)
        private final Integer angle;
        @InfoParam(value = ParamTag.DISTANCE, unit = InfoUnit.BLOCK)
        private final Double clearSight;
        @InfoParam(ParamTag.POSITION)
        private final Coords floor;
        @InfoParam(ParamTag.POSITION)
        private final Coords ceiling;
    }

    /** Two longer covered lines of sight separated by a measured obstruction. */
    @Data
    public static final class Fork {
        @InfoParam(ParamTag.DIRECTION)
        private final Integer leftAngle;
        @InfoParam(ParamTag.DIRECTION)
        private final Integer rightAngle;
        @InfoParam(ParamTag.OBSTRUCTION)
        private final Coords divider;
    }

    @Data
    public static final class Feature {
        @InfoParam(ParamTag.POSITION)
        private final Coords position;
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.ORIENTATION)
        private final String facing;
        @InfoParam(ParamTag.STATUS)
        private final String open;
        @InfoParam({ParamTag.EVIDENCE, ParamTag.TYPE})
        private final String overlappingPiece;
    }
}
