package mcbot.aniruf.perception.threat;

import lombok.experimental.UtilityClass;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.threat.domain.ThreatResult.Assessment;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Classifies perception threat rows without new risk thresholds or score cutoffs. */
@UtilityClass
public final class ThreatObservation {
    /**
     * Mode for a sampled contact that already has assessment, vigilance, and hostility from perception.
     * A missing {@code hostileToObserver} flag with no assessment and no vigilance is a non-threat (null), not UNKNOWN.
     */
    @InfoMethod({MethodTag.COMBAT, MethodTag.ASSESSMENT})
    public static ThreatObservationMode modeAtSample(@InfoParam(ParamTag.THREAT) Assessment assessment,
            @InfoParam(ParamTag.PRIORITY) Integer vigilance, @InfoParam(ParamTag.THREAT) Boolean hostile) {
        if (assessment != null) return ThreatObservationMode.CURRENT_CONFIRMED;
        if (vigilance != null && vigilance > 0) return ThreatObservationMode.RESIDUAL_VIGILANCE;
        if (Boolean.TRUE.equals(hostile)) return ThreatObservationMode.CURRENT_CONFIRMED;
        return null;
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.ASSESSMENT})
    public static ThreatObservationMode classify(@InfoParam(ParamTag.THREAT) Assessment assessment,
            @InfoParam(ParamTag.PRIORITY) Integer vigilance, @InfoParam(ParamTag.THREAT) Boolean hostile) {
        return modeAtSample(assessment, vigilance, hostile);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public static ThreatObservationMode fromContact(@InfoParam(ParamTag.EVIDENCE) PassiveFrame.Contact row) {
        if (row.getObservationMode() != null) return row.getObservationMode();
        return modeAtSample(row.getAssessment(), row.getVigilance(), row.getHostile());
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.ASSESSMENT})
    public static boolean currentAttack(@InfoParam(ParamTag.THREAT) ThreatObservationMode mode) {
        return mode == ThreatObservationMode.CURRENT_CONFIRMED;
    }
}