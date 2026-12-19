package mcbot.platform.api.aniruf.activity.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.activity.constant.AnirufActivityPhase;

/** Read-only activity observation for gameplay. */
@Data
public class AnirufActivityStateResult extends AnirufResult {
    @InfoParam(ParamTag.IDENTITY)
    private long requestId;
    @InfoParam(ParamTag.STATUS)
    private AnirufActivityPhase phase;
    @InfoParam(ParamTag.FAILURE)
    private String failureCode;
}