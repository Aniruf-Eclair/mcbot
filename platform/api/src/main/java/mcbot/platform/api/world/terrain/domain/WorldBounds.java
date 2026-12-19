package mcbot.platform.api.world.terrain.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Build interval [minY, maxY) and exact horizontal limits of the current world border. */
@Data
@AllArgsConstructor
public class WorldBounds {
    @InfoParam(ParamTag.POSITION)
    private Integer minY;
    @InfoParam(ParamTag.POSITION)
    private Integer maxY;
    @InfoParam(ParamTag.POSITION)
    private Double minX;
    @InfoParam(ParamTag.POSITION)
    private Double minZ;
    @InfoParam(ParamTag.POSITION)
    private Double maxX;
    @InfoParam(ParamTag.POSITION)
    private Double maxZ;
}
