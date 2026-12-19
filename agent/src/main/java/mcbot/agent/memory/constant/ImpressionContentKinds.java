package mcbot.agent.memory.constant;

import java.util.Set;

/** Aligns with {@link mcbot.agent.context.SegmentSummaries} page kinds; not extended for provenance metadata. */
public final class ImpressionContentKinds {
    public static final Set<String> KINDS = Set.of(
            "fact", "location", "commitment", "open", "correction", "retraction");

    private ImpressionContentKinds() {}
}