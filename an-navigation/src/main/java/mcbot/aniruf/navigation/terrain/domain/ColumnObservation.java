package mcbot.aniruf.navigation.terrain.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.terrain.TerrainRevision;

/** Server-side observation. Only the detached column is included in worker snapshots. */
@Data
public final class ColumnObservation {
    @InfoParam(ParamTag.EVIDENCE)
    private final TerrainColumn column;
    @InfoParam(ParamTag.REFERENCE)
    private final TerrainRevision revision;
    @InfoParam(ParamTag.STATUS)
    private final boolean stable;
}
