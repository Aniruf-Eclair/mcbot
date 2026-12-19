package mcbot.platform.api.block.domain;

import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;
import lombok.experimental.NonFinal;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/**
 * Only LOADED cells have air and typeKey values. For all other statuses both are null.
 * The three-argument constructor represents a loaded cell without a detailed inspection.
 */
@Value
@Accessors(fluent = true)
@RequiredArgsConstructor
@AllArgsConstructor
public class BlockSnapshot {
    @InfoParam(ParamTag.REFERENCE)
    @NonNull BlockRef ref;
    @InfoParam(ParamTag.OXYGEN)
    Boolean air;
    @InfoParam(ParamTag.TYPE)
    String typeKey;
    @InfoParam(ParamTag.STATUS)
    @NonFinal @NonNull TerrainStatus status = TerrainStatus.LOADED;
    @InfoParam(ParamTag.DETAIL)
    @NonFinal BlockDetailView details;
}
