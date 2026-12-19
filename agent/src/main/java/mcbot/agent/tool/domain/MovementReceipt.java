package mcbot.agent.tool.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.spatial.Vec3d;

/** Validated evidence for the current query, including optional world positions. */
@Data
public final class MovementReceipt implements BasicResult {
    private final MovementFacts facts;
    private final Vec3d origin;
    private final Vec3d finalFeet;
    private final Vec3d selectedTarget;
    private final Vec3d previousTarget;
    private final Vec3d originalTarget;
}
