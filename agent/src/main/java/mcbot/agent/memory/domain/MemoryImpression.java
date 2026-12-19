package mcbot.agent.memory.domain;

import java.util.List;
import java.util.Map;
import lombok.Data;
import lombok.With;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.UsageMode;
import mcbot.common.basic.BasicResult;

/**
 * Provenance-backed memory parallel to {@link mcbot.agent.context.domain.SegmentSummary}; not a replacement
 * for transcript evidence E.
 */
@Data
public final class MemoryImpression implements BasicResult {
    private final String impressionId;
    private final String contentKind;
    private final KnowledgeAttr knowledgeAttr;
  /** May be persisted for cache; {@link mcbot.agent.memory.ImpressionUsageModes} is authoritative at runtime. */
    @With
    private final UsageMode usageMode;
    private final List<MemorySource> sources;
    private final EvidenceAvailability evidenceAvailability;
    private final ImpressionProvenance provenance;
    private final Long observedAt;
    private final String region;
    private final Long lastVerifiedAt;
    private final String text;
    private final Map<String, String> structured;
    private final String retentionReason;
}