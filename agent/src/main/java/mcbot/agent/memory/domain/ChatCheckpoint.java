package mcbot.agent.memory.domain;

import java.util.List;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.protection.domain.ProtectionLeaseRecord;
import mcbot.common.basic.BasicResult;

/** A prefix of the transcript plus the complete turns still in working memory. */
@Data
@RequiredArgsConstructor
public final class ChatCheckpoint implements BasicResult {
    private final Long through;
    private final String boundary;
    private final String latestArchive;
    private final String summary;
    private final List<PublicChatTurn> turns;
    private final List<String> echoKeys;
    /** A local fallback can advance latestArchive without superseding a verified brief. */
    private String summaryArchive;
    private Integer compactedTurns;
    private Long localCompactedAt;
    private Integer modelWindow;
    private Long protectionSessionGeneration;
    private List<ProtectionLeaseRecord> protectionLeases;
}
