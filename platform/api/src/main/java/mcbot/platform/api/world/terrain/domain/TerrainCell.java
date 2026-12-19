package mcbot.platform.api.world.terrain.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** A lightweight batch sample. Both typeKey and air are absent for unobserved cells. */
@Data
@AllArgsConstructor
public class TerrainCell {
    @InfoParam(ParamTag.POSITION)
    private Coords position;
    @InfoParam(ParamTag.STATUS)
    private TerrainStatus status;
    @InfoParam(ParamTag.TYPE)
    private String typeKey;
    @InfoParam(ParamTag.OXYGEN)
    private Boolean air;
}
