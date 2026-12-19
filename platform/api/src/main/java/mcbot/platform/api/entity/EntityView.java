package mcbot.platform.api.entity;

import java.util.Optional;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;

/** Facing and eye position when the native entity exposes meaningful look data. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class EntityView {
    @InfoParam(value = {ParamTag.ORIENTATION, ParamTag.YAW}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE)
    float yaw;
    @InfoParam(value = {ParamTag.ORIENTATION, ParamTag.PITCH}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE)
    float pitch;
    @InfoParam(value = {ParamTag.POSITION, ParamTag.EYE}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    @NonNull VecCoords eyePosition;
    @InfoParam(value = {ParamTag.ORIENTATION, ParamTag.BODY_YAW}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE)
    @NonNull Optional<Float> bodyYaw;
    @InfoParam(value = {ParamTag.ORIENTATION, ParamTag.HEAD_YAW}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE)
    @NonNull Optional<Float> headYaw;
}
