package mcbot.aniruf.perception.block.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Air and type are unknown outside LOADED. Null details mean the adapter did not supply an inspection. */
@Data
public final class BlockView {
    @InfoParam(ParamTag.REFERENCE)
    private final BlockRef ref;
    @InfoParam(ParamTag.STATUS)
    private final TerrainStatus status;
    @InfoParam(ParamTag.OXYGEN)
    private final Boolean air;
    @InfoParam(ParamTag.TYPE)
    private final String typeKey;
    @InfoParam(ParamTag.DETAIL)
    private final BlockDetails details;
}
