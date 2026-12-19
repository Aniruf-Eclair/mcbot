package mcbot.attention.algorithm.spatial.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Measured pose from history; velocity is null when fewer than two continuous samples exist. */
@Data
public final class SubjectKinematics {
    @InfoParam(ParamTag.POSITION)
    private final List<Double> measuredPositionWorld;
    @InfoParam(ParamTag.VELOCITY)
    private final List<Double> measuredVelocityWorldBlocksPerClientTick;

    public static SubjectKinematics of(Vec3d position, Vec3d velocity) {
        List<Double> pos = position == null ? null : List.of(position.x(), position.y(), position.z());
        List<Double> vel = velocity == null ? null : List.of(velocity.x(), velocity.y(), velocity.z());
        return new SubjectKinematics(pos, vel);
    }
}