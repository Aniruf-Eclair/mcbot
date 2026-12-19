package mcbot.aniruf.navigation.reachable.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;

/** An empty target list requests the full reachable range. Otherwise preserve input order. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class ReachableParam extends AnirufParam {
    @InfoParam(ParamTag.AREA)
    private final NavigationBounds bounds;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final List<Vec3d> targets;
}
