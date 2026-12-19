package mcbot.aniruf.navigation.terrain.domain;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;

@Data
@RequiredArgsConstructor
@AllArgsConstructor
public final class TerrainColumn {
    @InfoParam(ParamTag.AREA)
    private final List<Box3d> solids;
    @InfoParam(ParamTag.RISK)
    private final List<Box3d> hazards;
    @InfoParam(ParamTag.UNKNOWN)
    private final List<Box3d> unknown;
    /** Sampled air cells relative to snapshot.min.y. Without this evidence no placement is permitted. */
    @InfoParam({ParamTag.STATUS, ParamTag.EVIDENCE})
    @Setter(AccessLevel.NONE)
    private Long airMask;
}
