package mcbot.attention.information.domain;

import static mcbot.common.information.enums.ParamTag.*;

import lombok.Data;
import lombok.ToString;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.spatial.Vec3d;

/** Detached comparison values. Rotating reference tokens are deliberately excluded. */
@Data
@ToString(onlyExplicitlyIncluded = true)
public final class Appearance implements BasicResult {
    @InfoParam(CATEGORY)
    private final Category category;
    @InfoParam(DISTANCE)
    private final Double distance;
    @InfoParam(POSITION)
    private final Vec3d point;

    /** A representative must cover the same facts and actionability, irrespective of identity and range. */
    @Data
    public static final class Category implements BasicResult {
        @InfoParam(TYPE)
        private final String type;
        @InfoParam(DIRECTION)
        private final String direction;
        @InfoParam(VISIBILITY)
        private final String visibility;
        @InfoParam(REFERENCE)
        private final boolean referenced;
    }
}
