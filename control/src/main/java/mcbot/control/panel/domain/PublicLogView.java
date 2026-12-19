package mcbot.control.panel.domain;

import lombok.Data;
import lombok.With;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Immutable per-save switches. A draft never mutates the last applied view. */
@Data
@With
public final class PublicLogView implements BasicResult {
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean enabled;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean errorsOnly;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean toolCalls;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean agentErrors;
}
