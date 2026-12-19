package mcbot.attention.algorithm.spatial.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.spatial.Vec3d;

/** One target's last measured point, motion and decomposition of the change in distance. */
@Data
public final class Approach implements BasicResult {
    private final Vec3d point;
    private final Vec3d velocity;
    private final Double closing;
    private final Double targetShare;
    private final Integer streak;
}
