package mcbot.platform.api.world.entities.domain;

import java.util.Objects;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Loader-neutral checks for {@link WorldEntitiesQueryParam}; does not touch MC state. */
public final class WorldEntitiesQueryValidation {
    private WorldEntitiesQueryValidation() {}

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static void validate(@InfoParam(ParamTag.GOAL) WorldEntitiesQueryParam param) {
        Objects.requireNonNull(param, "param");
        Objects.requireNonNull(param.getDimensionKey(), "dimensionKey");
        Objects.requireNonNull(param.getMin(), "min");
        Objects.requireNonNull(param.getMax(), "max");
        if (param.getMin().x() > param.getMax().x()
                || param.getMin().y() > param.getMax().y()
                || param.getMin().z() > param.getMax().z()) {
            throw new IllegalArgumentException("min must not exceed max on any axis");
        }
        Integer limit = param.getLimit();
        if (limit != null && limit < 0) {
            throw new IllegalArgumentException("limit must be non-negative when set");
        }
    }
}