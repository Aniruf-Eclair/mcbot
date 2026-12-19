package mcbot.platform.api.world.entities;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryParam;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;

/**
 * Loader-neutral axis-aligned entity lookup in one dimension.
 * Implemented in {@code platform/forge} via native level entity queries.
 */
public interface WorldEntitiesRead {
    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    WorldEntitiesQueryResult query(@InfoParam(ParamTag.GOAL) WorldEntitiesQueryParam param);
}