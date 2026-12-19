package mcbot.aniruf.motion.session.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Fixed world directions in Minecraft degrees, with a shallow tilt for vertical impressions. */
@Getter
@RequiredArgsConstructor
public enum IdleGazeSector {
    SOUTH(0f, 0f),
    SOUTHWEST(45f, 0f),
    WEST(90f, 0f),
    NORTHWEST(135f, 0f),
    NORTH(180f, 0f),
    NORTHEAST(-135f, 0f),
    EAST(-90f, 0f),
    SOUTHEAST(-45f, 0f),
    UP(null, -22.5f),
    DOWN(null, 22.5f),
    HERE(null, 0f);

    @InfoParam({ParamTag.DIRECTION, ParamTag.YAW})
    private final Float yaw;
    @InfoParam({ParamTag.DIRECTION, ParamTag.PITCH})
    private final float pitch;
}
