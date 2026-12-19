package mcbot.attention.gaze.domain;

import static mcbot.common.information.enums.InfoFrame.WORLD;
import static mcbot.common.information.enums.InfoUnit.DEGREE;
import static mcbot.common.information.enums.InfoUnit.TICK;
import static mcbot.common.information.enums.ParamTag.*;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.attention.gaze.enums.IdleGazeStage;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;

/** An action stage in publication order. Observed angles are supplied only after verifying the resulting pose. */
@Data
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor
public final class IdleGazeFeedbackParam extends AnirufParam {
    @InfoParam(REFERENCE)
    private Long generation;
    @InfoParam(DIMENSION)
    private String dimension;
    @InfoParam(value = SAMPLE_TICK, unit = TICK)
    private Long serverTick;
    @InfoParam(REFERENCE)
    private Long gazeId;
    @InfoParam(SOURCE)
    private boolean suggested;
    @InfoParam(STATUS)
    private IdleGazeStage stage;
    @InfoParam(value = {ORIENTATION, YAW, PREVIOUS}, frame = WORLD, unit = DEGREE)
    private Float fromYaw;
    @InfoParam(value = {ORIENTATION, PITCH, PREVIOUS}, frame = WORLD, unit = DEGREE)
    private Float fromPitch;
    @InfoParam(value = {ORIENTATION, YAW, EXPECTED}, frame = WORLD, unit = DEGREE)
    private Float expectedYaw;
    @InfoParam(value = {ORIENTATION, PITCH, EXPECTED}, frame = WORLD, unit = DEGREE)
    private Float expectedPitch;
    @InfoParam(value = {ORIENTATION, YAW, CURRENT}, frame = WORLD, unit = DEGREE)
    private Float observedYaw;
    @InfoParam(value = {ORIENTATION, PITCH, CURRENT}, frame = WORLD, unit = DEGREE)
    private Float observedPitch;
}
