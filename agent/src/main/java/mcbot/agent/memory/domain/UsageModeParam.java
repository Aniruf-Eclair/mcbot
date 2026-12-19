package mcbot.agent.memory.domain;

import lombok.Data;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.common.basic.BasicParam;

/** Inputs for {@link mcbot.agent.memory.ImpressionUsageModes#compute(UsageModeParam)}. */
@Data
public final class UsageModeParam implements BasicParam {
    private final KnowledgeAttr knowledgeAttr;
    private final ImpressionProvenance provenance;
    private final Double confidenceQ;
    private final Long lastVerifiedAt;
    private final Double tauState;
    private final EvidenceAvailability evidenceAvailability;
    private final Long nowMillis;
    private final Long verificationFreshMillis;
}