package mcbot.common.spatial;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** World-space look direction in Minecraft's coordinate convention. */
@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LookOrientation {
    @InfoParam(value = {ParamTag.ORIENTATION, ParamTag.YAW}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE)
    float yaw;
    @InfoParam(value = {ParamTag.ORIENTATION, ParamTag.PITCH}, frame = InfoFrame.WORLD, unit = InfoUnit.DEGREE)
    float pitch;
    @InfoParam(value = ParamTag.DIRECTION, frame = InfoFrame.WORLD)
    VecCoords vector;

    /** Returns null when the look angles are unavailable or invalid. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public static LookOrientation fromAngles(
            @InfoParam(ParamTag.YAW) float yaw, @InfoParam(ParamTag.PITCH) float pitch) {
        if (!Float.isFinite(yaw) || !(Math.abs(pitch) <= 90f)) return null;
        yaw %= 360f;
        if (yaw >= 180f) yaw -= 360f;
        if (yaw < -180f) yaw += 360f;
        double horizontal = Math.toRadians(yaw);
        double vertical = Math.toRadians(pitch);
        double cosPitch = Math.cos(vertical);
        var vector = new VecCoords(clean(-Math.sin(horizontal) * cosPitch), clean(-Math.sin(vertical)),
                clean(Math.cos(horizontal) * cosPitch));
        return new LookOrientation(yaw, pitch, vector);
    }

    private static double clean(double component) {
        return Math.abs(component) < 1e-15 ? 0 : component;
    }
}
