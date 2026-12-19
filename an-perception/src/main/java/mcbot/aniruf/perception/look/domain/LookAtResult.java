package mcbot.aniruf.perception.look.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;

/** Actual world orientation read from the bound body before starting the survey. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class LookAtResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private final boolean turned;
    @InfoParam(value = {ParamTag.ORIENTATION, ParamTag.YAW}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE)
    private final Float yaw;
    @InfoParam(value = {ParamTag.ORIENTATION, ParamTag.PITCH}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE)
    private final Float pitch;
}
