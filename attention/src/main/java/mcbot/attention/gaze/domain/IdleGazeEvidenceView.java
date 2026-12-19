package mcbot.attention.gaze.domain;

import static mcbot.common.information.enums.InfoFrame.WORLD;
import static mcbot.common.information.enums.InfoUnit.BLOCK;
import static mcbot.common.information.enums.InfoUnit.BLOCK_PER_TICK;
import static mcbot.common.information.enums.InfoUnit.DEGREE;
import static mcbot.common.information.enums.InfoUnit.TICK;
import static mcbot.common.information.enums.ParamTag.*;

import lombok.AllArgsConstructor;
import lombok.Data;
import mcbot.attention.gaze.enums.IdleGazeRange;
import mcbot.attention.gaze.enums.IdleGazeSector;
import mcbot.attention.gaze.enums.IdleGazeStrength;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.spatial.Vec3d;

/** One detached sample. The association key compares evidence within a binding and cannot resolve an entity. */
@Data
@AllArgsConstructor
public final class IdleGazeEvidenceView {
    @InfoParam(REFERENCE)
    private Long observationId;
    @InfoParam(value = SAMPLE_TICK, unit = TICK)
    private Long sampleTick;
    @InfoParam(value = {POSITION, EYE}, frame = WORLD, unit = BLOCK)
    private Vec3d eyePosition;
    @InfoParam(value = {ORIENTATION, YAW}, frame = WORLD, unit = DEGREE)
    private Float yaw;
    @InfoParam(value = {ORIENTATION, PITCH}, frame = WORLD, unit = DEGREE)
    private Float pitch;
    @InfoParam({SUBJECT, REFERENCE})
    private String associationKey;
    @InfoParam(value = DIRECTION, frame = WORLD)
    private IdleGazeSector sector;
    @InfoParam(DISTANCE)
    private IdleGazeRange range;
    @InfoParam(CONFIDENCE)
    private IdleGazeStrength strength;
    @InfoParam(TREND)
    private Boolean approaching;
    @InfoParam(TYPE)
    private String type;
    @InfoParam(THREAT)
    private Boolean hostile;
    @InfoParam(value = {POSITION, EVIDENCE}, frame = WORLD, unit = BLOCK)
    private Vec3d hitPos;
    @InfoParam(value = {VELOCITY, CURRENT}, frame = WORLD, unit = BLOCK_PER_TICK)
    private Vec3d velocity;
    @InfoParam(CATEGORY)
    private String soundClass;
    @InfoParam({CATEGORY, TYPE})
    private String soundKind;
    @InfoParam(QUANTITY)
    private Integer repeats;
}
