package mcbot.aniruf.perception.events.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.perception.common.ObservationLimits;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

@Getter
@RequiredArgsConstructor
public enum EvidenceRange {
    CLOSE("close"), NEAR("near"), OUTER("outer"), FAR("far");

    private final String label;

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    public static EvidenceRange at(@InfoParam(ParamTag.DISTANCE) double distance) {
        return distance <= 2 ? CLOSE : distance <= 4 ? NEAR : distance <= ObservationLimits.NEAR_RANGE ? OUTER : FAR;
    }
}
