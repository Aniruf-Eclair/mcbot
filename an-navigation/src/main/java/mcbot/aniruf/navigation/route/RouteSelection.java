package mcbot.aniruf.navigation.route;

import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.constant.NavigationLimits.MAX_RADIUS;
import static mcbot.aniruf.navigation.route.constant.RouteSelectionLimits.MIN_EXPLORATION_DISPLACEMENT;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.common.Targets;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.route.domain.RouteAnchor;
import mcbot.aniruf.navigation.route.domain.RouteSelectionParam;

/** Validated, detached constraints, independent of the caller's mutable request. */
final class RouteSelection {
    @InfoParam(ParamTag.RANGE)
    private final double radius;
    @InfoParam(ParamTag.CONSTRAINT)
    private final double minDisplacement;
    @InfoParam(ParamTag.COST)
    final double maxCost;
    @InfoParam(ParamTag.DIRECTION)
    private final Vec3d direction;
    @InfoParam(ParamTag.CONSTRAINT)
    private final double minCosine;
    @InfoParam(ParamTag.CONSTRAINT)
    private final double maxReverse;
    @InfoParam(ParamTag.TARGET)
    private final RouteAnchor anchor;
    @InfoParam(ParamTag.POSITION)
    private final Vec3d frozenOrigin;

    RouteSelection(@InfoParam(ParamTag.GOAL) RouteSelectionParam request) {
        anchor = request.getAnchor();
        radius = require(request.getRadius(), 0, MAX_RADIUS, "selection radius");
        double minimum = anchor == null ? MIN_EXPLORATION_DISPLACEMENT : 0;
        minDisplacement = require(request.getMinDisplacement(), minimum, radius, "minimum displacement");
        maxCost = require(request.getMaxCost(), 0, Double.MAX_VALUE, "route cost budget");
        var origin = request.getFrozenOrigin();
        frozenOrigin = origin == null ? null : Targets.require(origin);

        if (anchor != null) {
            Targets.require(anchor.getAnchor());
            double tolerance = require(anchor.getHorizontalTolerance(), 0, Double.MAX_VALUE, "horizontal tolerance");
            require(anchor.getVerticalTolerance(), 0, Double.MAX_VALUE, "vertical tolerance");
            require(anchor.getMinAnchorDistance(), 0, tolerance, "minimum anchor distance");
        }

        var sector = request.getDirection();
        if (sector == null) {
            direction = null;
            minCosine = 0;
            maxReverse = 0;
        } else {
            Vec3d vector = Targets.require(sector.getDirection());
            double length = Math.hypot(vector.x(), vector.z());
            if (vector.y() != 0 || !Double.isFinite(length) || length <= EPSILON) {
                throw new NavigationException("Expected a nonzero horizontal world direction");
            }
            direction = new Vec3d(vector.x() / length, 0, vector.z() / length);
            minCosine = Math.cos(Math.toRadians(require(sector.getHalfAngleDegrees(), 0, 90, "sector half-angle")));
            maxReverse = require(sector.getMaxReverseDisplacement(), 0, MAX_RADIUS, "maximum reverse displacement");
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    Vec3d origin(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d start) {
        return frozenOrigin == null ? start : frozenOrigin;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    Vec3d surfaceSeed() {
        return anchor == null ? null : anchor.getAnchor();
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    boolean contains(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d origin,
            @InfoParam(ParamTag.POSITION) Vec3d feet) {
        double x = feet.x() - origin.x(), z = feet.z() - origin.z();
        return Math.hypot(x, z) <= radius + EPSILON
                && (direction == null || projection(x, z) >= -maxReverse - EPSILON);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    boolean accepts(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d origin,
            @InfoParam(ParamTag.POSITION) Vec3d feet) {
        double x = feet.x() - origin.x(), z = feet.z() - origin.z();
        double distance = Math.hypot(x, z);
        if (distance + EPSILON < minDisplacement) return false;
        if (direction != null) {
            double forward = projection(x, z);
            if (forward <= EPSILON || forward + EPSILON < Math.max(minDisplacement, minCosine * distance)) {
                return false;
            }
        }
        if (anchor == null) return true;
        var reference = anchor.getAnchor();
        double horizontal = Math.hypot(feet.x() - reference.x(), feet.z() - reference.z());
        return horizontal + EPSILON >= anchor.getMinAnchorDistance()
                && horizontal <= anchor.getHorizontalTolerance() + EPSILON
                && Math.abs(feet.y() - reference.y()) <= anchor.getVerticalTolerance() + EPSILON;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private double projection(@InfoParam(ParamTag.POSITION) double x, @InfoParam(ParamTag.POSITION) double z) {
        return x * direction.x() + z * direction.z();
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static double require(Double value, @InfoParam(ParamTag.CONSTRAINT) double min,
            @InfoParam(ParamTag.CONSTRAINT) double max, @InfoParam(ParamTag.NAME) String name) {
        if (value == null || !Double.isFinite(value) || value < min || value > max) {
            throw new NavigationException("Invalid " + name + ", expected a finite value in " + min + ".." + max);
        }
        return value;
    }
}
