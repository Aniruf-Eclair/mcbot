package mcbot.aniruf.interact.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;

/** Look, brake, and use activity for one placement tick frame. */
@Data
@EqualsAndHashCode(callSuper = true)
public class BlockPlacementFrameParam extends AnirufParam {
    @InfoParam(ParamTag.SOURCE)
    private String sourceId;
    @InfoParam(ParamTag.PRIORITY)
    private int priority;
    @InfoParam(ParamTag.IDENTITY)
    private long requestId;
    @InfoParam(ParamTag.GOAL)
    private AnirufUseParam use;
    @InfoParam(ParamTag.ORIENTATION)
    private float aimYaw;
    @InfoParam(ParamTag.ORIENTATION)
    private float aimPitch;
    @InfoParam(ParamTag.STATUS)
    private boolean sneak;
}