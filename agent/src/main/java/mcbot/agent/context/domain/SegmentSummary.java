package mcbot.agent.context.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Every item is a quote from one of the two messages in the identified turn. */
@Data
public final class SegmentSummary implements BasicResult {
    private final String summary;
    private final List<Item> items;

    @Data
    public static final class Item implements BasicResult {
        private final String messageId;
        private final String source;
        private final String kind;
        private final String subject;
        private final String quote;
    }
}
