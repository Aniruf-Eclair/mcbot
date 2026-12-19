package mcbot.agent.memory;

import mcbot.agent.memory.constant.ImpressionLimits;
import mcbot.agent.memory.domain.UsageModeParam;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.UsageMode;

/** Runtime usage classification; persisted {@code usageMode} on impressions may be stale. */
public final class ImpressionUsageModes {
    private ImpressionUsageModes() {}

    /** State-mode threshold τ = D / (B + D) from the M0.1 cost model. */
    public static double tauState(double benefitB, double harmD) {
        if (benefitB < 0 || harmD < 0) return 1.0;
        double sum = benefitB + harmD;
        return sum <= 0 ? 1.0 : harmD / sum;
    }

    public static UsageMode compute(UsageModeParam param) {
        if (param == null || param.getKnowledgeAttr() == null || param.getEvidenceAvailability() == null) {
            return UsageMode.REQUIRES_VERIFICATION;
        }
        double q = param.getConfidenceQ() == null ? 0.0 : clamp(param.getConfidenceQ());
        double tau = param.getTauState() == null ? 0.5 : clamp(param.getTauState());
        EvidenceAvailability evidence = param.getEvidenceAvailability();
        KnowledgeAttr attr = param.getKnowledgeAttr();
        long fresh = param.getVerificationFreshMillis() == null
                ? ImpressionLimits.DEFAULT_VERIFICATION_FRESH_MS
                : param.getVerificationFreshMillis();

        if (evidence == EvidenceAvailability.LOST) {
            return q >= tau ? UsageMode.CLUE : UsageMode.REQUIRES_VERIFICATION;
        }
        if (evidence == EvidenceAvailability.IDENTITY_ONLY) {
            if (attr == KnowledgeAttr.WORLD_STATE) return UsageMode.REQUIRES_VERIFICATION;
            return q >= tau ? UsageMode.CLUE : UsageMode.REQUIRES_VERIFICATION;
        }
        if (attr == KnowledgeAttr.EXPERIENCE) {
            return UsageMode.REQUIRES_VERIFICATION;
        }
        if (attr == KnowledgeAttr.HISTORICAL) {
            return q >= tau ? UsageMode.FACT : UsageMode.CLUE;
        }
        // WORLD_STATE + retrievable evidence
        if (q < tau) return UsageMode.CLUE;
        if (evidence != EvidenceAvailability.RETRIEVABLE) {
            return UsageMode.REQUIRES_VERIFICATION;
        }
        if (worldStateVerificationFresh(param.getNowMillis(), param.getLastVerifiedAt(), fresh)) {
            return UsageMode.FACT;
        }
        return UsageMode.REQUIRES_VERIFICATION;
    }

    /**
     * WORLD_STATE may be {@link UsageMode#FACT} only when both clocks are positive epoch millis and
     * {@code 0 <= now - verified <= freshMillis}.
     */
    static boolean worldStateVerificationFresh(Long nowMillis, Long lastVerifiedAt, long freshMillis) {
        if (nowMillis == null || nowMillis <= 0L) return false;
        if (lastVerifiedAt == null || lastVerifiedAt <= 0L) return false;
        long now = nowMillis;
        long verified = lastVerifiedAt;
        if (verified > now) return false;
        long age = now - verified;
        return age <= freshMillis;
    }

    public static boolean mayPresentAsFact(UsageMode mode, EvidenceAvailability evidence) {
        return mode == UsageMode.FACT && evidence == EvidenceAvailability.RETRIEVABLE;
    }

    private static double clamp(double value) {
        if (value < 0) return 0;
        if (value > 1) return 1;
        return value;
    }
}