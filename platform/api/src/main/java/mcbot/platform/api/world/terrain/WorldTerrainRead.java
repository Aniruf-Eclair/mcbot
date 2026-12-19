package mcbot.platform.api.world.terrain;

import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import mcbot.platform.api.world.terrain.domain.TerrainQueryResult;
import mcbot.platform.api.world.terrain.domain.WorldBounds;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Server-thread reads only. Never request a chunk load to answer a query. */
public interface WorldTerrainRead {
    /** Current build height and horizontal world border. Empty for an unknown dimension. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    Optional<WorldBounds> bounds(@InfoParam(ParamTag.DIMENSION) String dimensionKey);

    /** Whether the position is in bounds and its chunk is loaded, without sampling block state. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    TerrainStatus status(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) BlockRef block);

    /** Watch the entire X/Z column without loading it. Empty means no cross-tick reuse is safe. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    default Optional<TerrainRevision> watch(@InfoParam(ParamTag.REFERENCE) BlockRef block) {
        return Optional.empty();
    }

    /** One cell per requested block, including unobserved positions. X varies fastest, then Z, then Y. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    TerrainQueryResult sample(@InfoParam(ParamTag.GOAL) TerrainQueryParam param);
}
