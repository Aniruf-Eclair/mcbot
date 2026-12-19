package mcbot.platform.api.aniruf.activity.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

@Data
public class AnirufMeleePressActivityParam extends AnirufParam {
    @InfoParam(ParamTag.IDENTITY)
    private long requestId;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    private EntityRef target;
    /**
     * Minimum {@code attackStrength} before one swing; ignored when {@link #immediateWeak} is {@code true}.
     */
    @InfoParam(ParamTag.CONSTRAINT)
    private Double minAttackStrength;
    /** When {@code true}, attack once immediately at current strength (weak hit allowed). */
    @InfoParam(ParamTag.CONSTRAINT)
    private boolean immediateWeak;
    @InfoParam(ParamTag.DEADLINE)
    private Long timeoutAtWorldTime;
}