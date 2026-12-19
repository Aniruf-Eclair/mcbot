package mcbot.aniruf.posture.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;

/** Synchronous controlled-body geometry extracted from {@code EntityDetailRead}. */
@Data
@EqualsAndHashCode(callSuper = true)
public class PostureGeometry extends AnirufResult {
    @InfoParam(ParamTag.AREA)
    private Box3d bodyBox;
    @InfoParam(ParamTag.POSITION)
    private Vec3d feet;
    @InfoParam(ParamTag.POSITION)
    private Vec3d eye;
    @InfoParam(ParamTag.RANGE)
    private Double halfWidth;
    @InfoParam(ParamTag.DISTANCE)
    private Float standingHeight;
}