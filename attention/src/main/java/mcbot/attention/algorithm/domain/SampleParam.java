package mcbot.attention.algorithm.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class SampleParam<T> implements BasicParam {
    private final Long tick;
    private final Long sampleId;
    private final String source;
    private final T value;
}
