package mcbot.attention.observation.domain;

import lombok.Value;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.enums.PassiveVisualReason;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** An observed subject that merits checking in this public query's optional image. */
@Value
public class PassiveVisualFocus {
    @InfoParam(ParamTag.EVIDENCE)
    ObservedFrame frame;
    @InfoParam(ParamTag.SUBJECT)
    SubjectKey subject;
    @InfoParam(ParamTag.PRIORITY)
    PassiveVisualReason reason;
}
