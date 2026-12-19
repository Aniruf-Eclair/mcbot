package mcbot.attention.information.domain;

import java.util.Set;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Detached single-subject observation. A cached sample and all its projections share one tick and id. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class ObservationParam extends AnirufParam {
    /** One clock supplied by capture, independent of clocks inside the payload. */
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long tick;
    /** Strictly increasing for independent samples, including those in the same tick. */
    @InfoParam(ParamTag.IDENTITY)
    private final Long sampleId;
    @InfoParam(ParamTag.SOURCE)
    private final String source;
    @InfoParam(ParamTag.METADATA)
    private final Set<MethodTag> tags;
    /** May be absent if the result supplies its own entity identity. */
    @ToString.Exclude
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final Object subject;
    @ToString.Exclude
    @InfoParam(ParamTag.RESULT)
    private final Object result;
}
