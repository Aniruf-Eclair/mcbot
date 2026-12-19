package mcbot.aniruf.perception.events.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.aniruf.perception.events.enums.EvidenceCoverage;
import mcbot.aniruf.perception.events.enums.EvidenceRange;
import mcbot.aniruf.perception.events.enums.SoundKind;
import mcbot.aniruf.perception.events.enums.WorldSector;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.AnirufRef;

/** Most recent audible events, newest first. Version tracks additions and updates. Rows expire by sample tick. */
@Data
@EqualsAndHashCode(callSuper = true)
@InfoEntity({MethodTag.SOUND, MethodTag.MEMORY})
public final class PassiveSoundResult extends AnirufResult {
    /** Compare bindings by object identity. */
    @InfoParam({SUBJECT, REFERENCE}) private final AnirufRef binding;
    @InfoParam(DIMENSION) private final String dimension;
    @InfoParam(value = TIMESTAMP, unit = InfoUnit.TICK) private final Long serverTick;
    @InfoParam(IDENTITY) private final Long version;
    @InfoParam(LIMITATION) private final EvidenceCoverage coverage;
    @InfoParam(TRUNCATED) private final boolean truncated;
    @InfoParam({COLLECTION, EVIDENCE}) private final List<Observation> observations;

    @Data
    public static final class Observation {
        /** The event ID survives merging; this row's version identifies the latest occurrence. */
        @InfoParam(IDENTITY) private final Long observationId;
        @InfoParam(CURRENT) private final Long version;
        @InfoParam(value = SAMPLE_TICK, unit = InfoUnit.TICK) private final Long sampleTick;
        @InfoParam(value = TIMESTAMP, unit = InfoUnit.TICK) private final Long firstTick;
        @InfoParam(value = {POSITION, EYE}, frame = InfoFrame.WORLD) private final VecCoords eyePosition;
        @InfoParam(value = {ORIENTATION, YAW}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE) private final Float yaw;
        @InfoParam(value = {ORIENTATION, PITCH}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE) private final Float pitch;
        @InfoParam(REFERENCE) private final String associationKey;
        @InfoParam(value = DIRECTION, frame = InfoFrame.WORLD) private final WorldSector sector;
        @InfoParam(RANGE) private final EvidenceRange range;
        @InfoParam(TYPE) private final String soundClass;
        @InfoParam(CATEGORY) private final SoundKind kind;
        @InfoParam(QUANTITY) private final Integer repeats;
    }
}
