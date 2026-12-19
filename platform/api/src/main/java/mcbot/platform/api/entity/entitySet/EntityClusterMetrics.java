package mcbot.platform.api.entity.entitySet;

import java.util.List;
import java.util.Optional;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.constant.EntitySetTrackingDefaults;
import mcbot.platform.api.entity.entitySet.domain.EntitySetProfile;

/** Computes {@link EntitySetProfile} from member snapshots. */
public final class EntityClusterMetrics {
    private static final double UNIT_EPSILON_SQ = 1e-6;

    private EntityClusterMetrics() {}

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static EntitySetProfile compute(
            @InfoParam(ParamTag.PARTICIPANT) List<EntitySnapshot> members,
            @InfoParam(ParamTag.DIRECTION) double velocityMinForDirection) {
        if (members.isEmpty())
            return new EntitySetProfile(VecCoords.of(0, 0, 0), 0, Optional.empty(), 0);

        double cx = 0;
        double cy = 0;
        double cz = 0;
        double sumVx = 0;
        double sumVy = 0;
        double sumVz = 0;
        double sumSpeed = 0;
        int n = members.size();
        for (var snapshot : members) {
            var position = snapshot.placement().position();
            cx += position.x();
            cy += position.y();
            cz += position.z();
            var velocity = snapshot.kinematics().velocity();
            sumVx += velocity.x();
            sumVy += velocity.y();
            sumVz += velocity.z();
            sumSpeed += length3(velocity.x(), velocity.y(), velocity.z());
        }
        cx /= n;
        cy /= n;
        cz /= n;
        var center = VecCoords.of(cx, cy, cz);

        double radius = EntitySetTrackingDefaults.MIN_RADIUS_FLOOR;
        for (var snapshot : members) {
            var position = snapshot.placement().position();
            double distance = length3(position.x() - cx, position.y() - cy, position.z() - cz);
            if (distance > radius) radius = distance;
        }
        if (n == 1 && radius < EntitySetTrackingDefaults.MIN_RADIUS_FLOOR)
            radius = EntitySetTrackingDefaults.MIN_RADIUS_FLOOR;

        double sumNorm = length3(sumVx, sumVy, sumVz);
        Optional<VecCoords> direction = Optional.empty();
        double cohesion = 0;
        if (sumSpeed > 0) cohesion = Math.min(1, sumNorm / sumSpeed);
        if (sumNorm >= velocityMinForDirection)
            direction = Optional.of(unit(sumVx / sumNorm, sumVy / sumNorm, sumVz / sumNorm));

        return new EntitySetProfile(center, radius, direction, cohesion);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static VecCoords lerpCenter(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) VecCoords to, double alpha) {
        return VecCoords.of(
                from.x() + (to.x() - from.x()) * alpha,
                from.y() + (to.y() - from.y()) * alpha,
                from.z() + (to.z() - from.z()) * alpha);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static double lerp(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) double from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) double to, double alpha) {
        return from + (to - from) * alpha;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static Optional<VecCoords> dampDirection(
            @InfoParam({ParamTag.PREVIOUS, ParamTag.POSITION})
            Optional<VecCoords> previous, @InfoParam(ParamTag.POSITION) Optional<VecCoords> observed, double alpha) {
        if (observed.isPresent())
            return Optional.of(lerpUnit(previous.orElse(observed.get()), observed.get(), alpha));
        if (previous.isEmpty()) return Optional.empty();
        double half = alpha * 0.5;
        var decayed = lerpUnit(previous.get(), zero(), half);
        double lengthSq = decayed.x() * decayed.x() + decayed.y() * decayed.y() + decayed.z() * decayed.z();
        return lengthSq < UNIT_EPSILON_SQ ? Optional.empty() : Optional.of(decayed);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    static VecCoords lerpUnit(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) VecCoords to, double alpha) {
        double x = from.x() + (to.x() - from.x()) * alpha;
        double y = from.y() + (to.y() - from.y()) * alpha;
        double z = from.z() + (to.z() - from.z()) * alpha;
        return unit(x, y, z);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static VecCoords zero() {
        return new VecCoords(0, 0, 0);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static VecCoords unit(@InfoParam(ParamTag.POSITION) double x,
            @InfoParam(ParamTag.POSITION) double y, @InfoParam(ParamTag.POSITION) double z) {
        double length = length3(x, y, z);
        if (length < 1e-9) return zero();
        return new VecCoords(x / length, y / length, z / length);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static double length3(@InfoParam(ParamTag.POSITION) double x,
            @InfoParam(ParamTag.POSITION) double y, @InfoParam(ParamTag.POSITION) double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }
}