package mcbot.platform.api.aniruf.control.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;

/** One locomotion contributor for session control arbitration. */
@Data
public class AnirufControlOfferParam extends AnirufParam {
    @InfoParam(ParamTag.SOURCE)
    private String sourceId;
    @InfoParam(ParamTag.PRIORITY)
    private int priority;
    /** Inclusive world-time expiry; {@code null} = no expiry. */
    @InfoParam(ParamTag.DEADLINE)
    private Long expiresAtWorldTime;
    @InfoParam(ParamTag.GOAL)
    private AnirufLocomotionParam locomotion;
    /** Fixed Minecraft yaw in degrees for a ground walk, replacing relative locomotion when present. */
    @InfoParam(ParamTag.ORIENTATION)
    private Double worldHeadingDeg;
    /** Ground walk magnitude in [0, 1], required when a world heading is supplied. */
    @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY})
    private Double worldMagnitude;
    /** Sprint intent for world-relative movement; {@code null} or {@code false} keeps walk/sneak pace. */
    @InfoParam(ParamTag.STATUS)
    private Boolean worldSprint;
    /** Sneak intent for world-relative movement. */
    @InfoParam(ParamTag.STATUS)
    private Boolean worldSneak;
}
