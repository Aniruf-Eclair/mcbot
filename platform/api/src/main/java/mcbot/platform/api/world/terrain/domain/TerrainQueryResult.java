package mcbot.platform.api.world.terrain.domain;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class TerrainQueryResult extends AnirufResult {
    @InfoParam(ParamTag.COLLECTION)
    private List<TerrainCell> cells;
}
