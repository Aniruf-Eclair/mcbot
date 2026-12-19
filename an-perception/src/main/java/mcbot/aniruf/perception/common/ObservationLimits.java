package mcbot.aniruf.perception.common;

import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionMarginParam;
import mcbot.platform.api.entity.vision.constant.VisionLimits;

public final class ObservationLimits {
    public static final double NEAR_RANGE = 6;
    public static final int FRONT_HORIZONTAL = 120;
    public static final int FRONT_VERTICAL = 90;

    private ObservationLimits() {}

    @InfoMethod({MethodTag.VISION, MethodTag.CONTACT})
    public static VisionMarginParam margin(@InfoParam(ParamTag.RANGE) double radius,
            @InfoParam(ParamTag.CONSTRAINT) int limit) {
        return new VisionMarginParam(75f, Math.min(NEAR_RANGE, radius), Math.min(8, limit));
    }

    public static void range(Double range) {
        if (range == null || !(range > 0 && range <= VisionLimits.MAX_RANGE)) {
            throw new PerceptionException("Range must be in (0, " + VisionLimits.MAX_RANGE + "]");
        }
    }

    public static void halfAngle(Float angle) {
        if (angle != null && !(angle >= 0 && angle <= 180)) {
            throw new PerceptionException("Field half-angles must be in [0, 180] degrees");
        }
    }
}
