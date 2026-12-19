package mcbot.platform.api.world.entities.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.entities.WorldEntitiesRead;

/** Axis-aligned box entity query for {@link WorldEntitiesRead#query}. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorldEntitiesQueryParam implements BasicParam {
    @InfoParam(ParamTag.DIMENSION)
    @NonNull String dimensionKey;
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION})
    @NonNull VecCoords min;
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION})
    @NonNull VecCoords max;
    @InfoParam(ParamTag.REFERENCE)
    EntityRef exclude;
    @InfoParam(ParamTag.CONSTRAINT)
    boolean pickableOnly = true;
    /** When non-null, caps how many entities are returned (order is loader-defined). */
    @InfoParam(ParamTag.CONSTRAINT)
    Integer limit;
}