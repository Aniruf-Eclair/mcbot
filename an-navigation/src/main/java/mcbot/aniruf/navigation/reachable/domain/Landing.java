package mcbot.aniruf.navigation.reachable.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.enums.SearchStatus;

@Data
public final class Landing {
    @InfoParam(ParamTag.POSITION)
    private final Vec3d feet;
    @InfoParam(ParamTag.STATUS)
    private final SearchStatus status;
    @InfoParam(ParamTag.COST)
    private final Double cost;
}
