package mcbot.agent.memory.domain;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.basic.BasicResult;

/** Commit archive references and the post-compaction restore point in one rename. */
@Data
@AllArgsConstructor
@RequiredArgsConstructor
public final class ChatArchiveIndex implements BasicResult {
    private final List<Entry> entries;
    private final ChatCheckpoint checkpoint;
    @Setter(AccessLevel.NONE)
    private List<Segment> segments;

    /** Optional, bounded search metadata. A null digest marks a page awaiting a summary. */
    @Data
    public static final class Segment implements BasicResult {
        private final String id;
        private final String digest;
        private final String signature;
        private final List<String> revisions;
    }

    @Data
    public static final class Entry implements BasicResult {
        private final String id;
        private final Integer count;
        private final String firstAt;
        private final String lastAt;
    }
}
