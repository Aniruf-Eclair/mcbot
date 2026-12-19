package mcbot.attention.observation.domain;

import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** A bounded, positive-only sample. Missing rows never certify disappearance. */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(onlyExplicitlyIncluded = true)
public final class ObservedFrame extends AnirufResult {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final Object binding;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long tick;
    @InfoParam({ParamTag.SAMPLE_TICK, ParamTag.EVIDENCE})
    private final Long worldTick;
    @InfoParam({ParamTag.POSITION, ParamTag.EYE})
    private final Vec3d eye;
    @InfoParam({ParamTag.VISIBILITY, ParamTag.EVIDENCE})
    private final Map<SubjectKey, ObservedContact> contacts;
}
