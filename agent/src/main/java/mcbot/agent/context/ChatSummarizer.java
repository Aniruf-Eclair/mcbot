package mcbot.agent.context;

import java.io.IOException;
import mcbot.agent.context.domain.PublicChatSummaryInput;
import mcbot.agent.context.domain.SegmentSummary;

/** One isolated background request for a single archive page. No tools or prior summaries. */
@FunctionalInterface
public interface ChatSummarizer {
    SegmentSummary summarize(PublicChatSummaryInput input) throws IOException;
}
