package mcbot.aniruf.perception.threat.domain;

import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

@Data
@EqualsAndHashCode(callSuper = true)
@InfoEntity({MethodTag.COMBAT, MethodTag.ASSESSMENT})
public final class ThreatResult extends AnirufResult {
    @InfoParam(ParamTag.THREAT)
    private final Map<EntityRef, Assessment> assessments;
    /** Only reacquired contacts without a current threat assessment. Never implies hostility. */
    @InfoParam(ParamTag.PRIORITY)
    private final Map<EntityRef, Integer> vigilance;

    /** Scores are relative 0–100 priorities, not hit probabilities. Only the score carries history. */
    @Data
    public static final class Assessment {
        @InfoParam(ParamTag.RISK)
        private final Integer score;
        @InfoParam({ParamTag.RISK, ParamTag.EXPECTED})
        private final Integer potential;
        @InfoParam(ParamTag.URGENCY)
        private final Integer urgency;
        @InfoParam(ParamTag.CONFIDENCE)
        private final Integer confidence;
        @InfoParam(ParamTag.RANGE)
        private final Double meleeReach;
        @InfoParam(ParamTag.LIMITATION)
        private final Boolean rangedReachUnknown;
    }
}
