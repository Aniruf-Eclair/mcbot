package mcbot.attention.focus.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Time-limited link to an observed subject. Carries no authorization to use a reference. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class FocusReference extends AnirufResult {
    @InfoParam(ParamTag.REFERENCE)
    private final SubjectKey key;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long tick;
}
