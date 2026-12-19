package mcbot.aniruf.perception.survey.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.aniruf.perception.events.enums.EvidenceCoverage;
import mcbot.aniruf.perception.events.enums.EvidenceRange;
import mcbot.aniruf.perception.events.enums.WorldSector;
import mcbot.aniruf.perception.survey.enums.EvidenceStrength;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.AnirufRef;

/** One detached passive visual publication. Every row was sampled at this server tick and pose. */
@Data
@EqualsAndHashCode(callSuper = true)
@InfoEntity({MethodTag.VISION, MethodTag.CONTACT, MethodTag.OBSERVATION})
public final class PassiveVisionResult extends AnirufResult {
    /** Compare bindings by object identity. */
    @InfoParam({SUBJECT, REFERENCE}) private final AnirufRef binding;
    @InfoParam(DIMENSION) private final String dimension;
    @InfoParam(value = SAMPLE_TICK, unit = InfoUnit.TICK) private final Long serverTick;
    @InfoParam(IDENTITY) private final Long version;
    @InfoParam(value = {POSITION, EYE}, frame = InfoFrame.WORLD) private final VecCoords eyePosition;
    @InfoParam(value = {ORIENTATION, YAW}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE) private final Float yaw;
    @InfoParam(value = {ORIENTATION, PITCH}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE) private final Float pitch;
    @InfoParam(EVIDENCE) private final Source<Central> center;
    @InfoParam(EVIDENCE) private final Source<Impression> peripheral;
    @InfoParam(EVIDENCE) private final Source<Impression> intuition;

    @Data
    public static final class Source<T> {
        @InfoParam(LIMITATION) private final EvidenceCoverage coverage;
        @InfoParam(TRUNCATED) private final boolean truncated;
        @InfoParam({COLLECTION, EVIDENCE}) private final List<T> observations;
    }

    @Data
    public static final class Central {
        @InfoParam(IDENTITY) private final Long observationId;
        @InfoParam(REFERENCE) private final String associationKey;
        @InfoParam(value = POSITION, frame = InfoFrame.WORLD) private final VecCoords hitPos;
        @InfoParam(RANGE) private final EvidenceRange range;
        @InfoParam(TYPE) private final String type;
        @InfoParam(THREAT) private final Boolean hostile;
        @InfoParam(value = VELOCITY, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK_PER_TICK)
        private final VecCoords velocity;
    }

    @Data
    public static final class Impression {
        @InfoParam(IDENTITY) private final Long observationId;
        @InfoParam(REFERENCE) private final String associationKey;
        @InfoParam(value = DIRECTION, frame = InfoFrame.WORLD) private final WorldSector sector;
        @InfoParam(RANGE) private final EvidenceRange range;
        @InfoParam(CONFIDENCE) private final EvidenceStrength strength;
        @InfoParam(TREND) private final Boolean approaching;
        @InfoParam(value = VELOCITY, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK_PER_TICK)
        private final VecCoords velocity;
    }
}
