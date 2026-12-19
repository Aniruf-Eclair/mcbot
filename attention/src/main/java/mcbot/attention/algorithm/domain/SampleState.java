package mcbot.attention.algorithm.domain;

import java.util.Set;
import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Snapshot after one independent sample. Sources describe this sample only. */
@Data
public final class SampleState<T> implements BasicResult {
    private final Long tick;
    private final Long sampleId;
    private final Set<String> sources;
    private final T value;
    private final T previous;
    private final T delta;
    /** Absolute scalar change or length of the vector change. */
    private final Double magnitude;
    /** Delta per capture tick, absent without a positive elapsed time. */
    private final T rate;
    /** Null until two independent measurements differ. */
    private final Long lastChangedTick;
    private final Long observations;
}
