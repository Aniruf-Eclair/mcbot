package mcbot.platform.api.entity.entitySet.domain;

import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/**
 * Summary geometry and motion tendency for one {@link EntitySet}.
 *
 * <p>{@code direction}, when present, is a unit vector in world space (not re-rounded via {@link VecCoords#of}).
 * For cyclic or oscillating set motion, prefer {@link mcbot.platform.api.entity.entitySet.motion.EntitySetMotionAnalyzer}.
 */
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public class EntitySetProfile {
    @InfoParam(ParamTag.POSITION)
    @NonNull VecCoords center;
    @InfoParam(ParamTag.RANGE)
    double radius;
    @InfoParam(ParamTag.DIRECTION)
    @NonNull Optional<VecCoords> direction;
    @InfoParam(ParamTag.RELATION)
    double cohesion;
}