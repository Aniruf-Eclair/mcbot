package mcbot.attention.observation.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** World-space entity origin from the same tick as the positive line-of-sight hit. */
@Data
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public final class ObservedContact extends AnirufResult {
    @InfoParam(ParamTag.TYPE)
    private final String type;
    @InfoParam({ParamTag.POSITION, ParamTag.ENTITY_ORIGIN})
    private final Vec3d position;
    /** Current attack evidence only. Historical vigilance and unknown intent stay false/null here. */
    @InfoParam({ParamTag.THREAT, ParamTag.CURRENT})
    private final Boolean threat;
    @InfoParam(ParamTag.THREAT)
    private final Boolean hostileToObserver;
    @InfoParam(ParamTag.RISK)
    private final Integer risk;
    @InfoParam(ParamTag.PRIORITY)
    private final Integer vigilance;
    @InfoParam(ParamTag.LIMITATION)
    private final Boolean rangedReachUnknown;
    @InfoParam(ParamTag.RANGE)
    private final Double meleeReach;
    /** {@link mcbot.aniruf.perception.threat.enums.ThreatObservationMode} name from perception; not reinterpreted here. */
    @InfoParam(ParamTag.THREAT)
    private final String observationMode;

    public ObservedContact(String type, Vec3d position, Boolean threat) {
        this(type, position, threat, null, null, null, null, null, null);
    }

    public ObservedContact(String type, Vec3d position, Boolean threat, Boolean hostileToObserver, Integer risk,
            Integer vigilance, Boolean rangedReachUnknown, Double meleeReach) {
        this(type, position, threat, hostileToObserver, risk, vigilance, rangedReachUnknown, meleeReach, null);
    }
}
