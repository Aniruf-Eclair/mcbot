package mcbot.aniruf.navigation.explore.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

@Data
public final class ExploredPoint {
    @InfoParam(ParamTag.POSITION)
    private final Vec3d feet;
    @InfoParam(ParamTag.DISTANCE)
    private final Integer depth;
}
