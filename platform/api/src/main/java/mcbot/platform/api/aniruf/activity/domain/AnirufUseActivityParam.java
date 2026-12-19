package mcbot.platform.api.aniruf.activity.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;

/** R0 stub: one-shot use wrapped as an activity for API symmetry. */
@Data
public class AnirufUseActivityParam extends AnirufParam {
    @InfoParam(ParamTag.IDENTITY)
    private long requestId;
    @InfoParam(ParamTag.GOAL)
    private AnirufUseParam use;
}