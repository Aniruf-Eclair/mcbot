package mcbot.agent.context.domain;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.ToIntFunction;
import lombok.Data;
import lombok.ToString;
import mcbot.agent.context.ChatSummarizer;
import mcbot.common.basic.BasicParam;

/** History allowance excludes the system prompt and the incoming player line. */
@Data
public final class PublicChatInput implements BasicParam {
    private final String stampedLine;
    private final Integer historyTokens;
    private final ToIntFunction<String> estimate;
    private final ChatSummarizer summarizer;
    private final BooleanSupplier aborted;
    private transient UUID playerUuid;
    /** Server-thread eager append already recorded in the transcript; begin must consume it once. */
    @ToString.Exclude private transient TranscriptEntry prewrittenUser;
    @ToString.Exclude private transient PublicChatSelfResult self;
    /** Projection can be starved by a single huge query. Durable compaction ratios use the full model window. */
    private Integer historyChars;
    private Integer historyEntries;
    private Integer compactionTokens;
    private Integer summaryInputTokens;
    private Integer summaryPromptTokens;
}
