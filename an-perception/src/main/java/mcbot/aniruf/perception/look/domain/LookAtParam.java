package mcbot.aniruf.perception.look.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;
import org.springframework.lang.Nullable;

/** Relative angles in degrees (+right, +down), one world point, or one recent observation. */
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
public final class LookAtParam extends AnirufParam {
    @InfoParam(value = {ParamTag.DELTA, ParamTag.YAW}, frame = InfoFrame.SELF, unit = InfoUnit.DEGREE)
    @Nullable private Double yaw;
    @InfoParam(value = {ParamTag.DELTA, ParamTag.PITCH}, frame = InfoFrame.SELF, unit = InfoUnit.DEGREE)
    @Nullable private Double pitch;
    @InfoParam(value = {ParamTag.TARGET, ParamTag.POSITION}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    @Nullable private Double x;
    @InfoParam(value = {ParamTag.TARGET, ParamTag.POSITION}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    @Nullable private Double y;
    @InfoParam(value = {ParamTag.TARGET, ParamTag.POSITION}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    @Nullable private Double z;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    @Nullable private String referenceId;
}
