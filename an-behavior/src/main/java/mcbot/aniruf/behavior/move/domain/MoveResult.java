package mcbot.aniruf.behavior.move.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.enums.MoveStage;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.aniruf.AnirufRef;

/** Internal receipt with observed feet and the public movement facts. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class MoveResult extends AnirufResult {
    @InfoParam(ParamTag.RESULT)
    private final MoveOutcome outcome;
    @InfoParam(ParamTag.STATUS)
    private final MoveStage stage;
    @InfoParam(ParamTag.STATUS)
    private final boolean started;
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final Vec3d origin;
    @InfoParam(ParamTag.POSITION)
    private final Vec3d finalFeet;
    @InfoParam({ParamTag.DISTANCE, ParamTag.DELTA})
    private final Double actualDisplacement;
    @InfoParam(ParamTag.DISTANCE)
    private final Double requestedDistance;
    @InfoParam(ParamTag.PROGRESS)
    private final Double forwardProgress;
    @InfoParam(ParamTag.REASON)
    private final String stopReason;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION, ParamTag.CURRENT})
    private final Vec3d selectedTarget;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION, ParamTag.PREVIOUS})
    private final Vec3d previousTarget;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final Boolean horizontalContact;
    @ToString.Exclude
    @InfoEntity(MethodTag.SELF)
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private transient AnirufRef binding;
    @ToString.Exclude
    @InfoEntity(MethodTag.SELF)
    @InfoParam(value = {ParamTag.SAMPLE_TICK, ParamTag.CURRENT}, unit = InfoUnit.TICK)
    private transient Long sampleTick;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private Vec3d originalTarget;
    @InfoParam({ParamTag.DISTANCE, ParamTag.PROGRESS})
    private Double remainingDistance;
}
