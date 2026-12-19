package mcbot.aniruf.navigation.terrain;

import java.util.Optional;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;

/** Detached calculations for a single destination. Only the bounded direct check runs inline. */
public interface TerrainProbe<R extends AnirufResult> {
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    Vec3d target();
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    Optional<R> direct(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot);
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    Optional<R> local(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot);
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    R calculate(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot);
}
