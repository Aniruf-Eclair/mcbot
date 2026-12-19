package mcbot.aniruf.behavior.move.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;

/** Absolute feet position in the controlled body's dimension. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class MoveParam extends AnirufParam {
    @InfoParam(ParamTag.DIMENSION)
    private final String dimension;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d target;
    @InfoParam(ParamTag.CONSTRAINT)
    private boolean preempt;
    /** Omit for a level walk. An explicit policy enables steps, jumps and drops up to three blocks. */
    @InfoParam(ParamTag.CONSTRAINT)
    private RoutePolicy policy;
    /** Ordered subset of PlacementBlocks.COMMON. Empty by default, even with a positive budget. */
    @InfoParam(ParamTag.COLLECTION)
    private List<String> allowedBlocks = List.of();
}
