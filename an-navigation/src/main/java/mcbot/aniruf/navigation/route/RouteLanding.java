package mcbot.aniruf.navigation.route;

import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.route.constant.RouteSelectionLimits.DIRECTION_HALF_ANGLE;
import static mcbot.aniruf.navigation.route.constant.RouteSelectionLimits.MAX_REVERSE_DISTANCE;
import static mcbot.aniruf.navigation.route.constant.RouteSelectionLimits.MIN_EXPLORATION_DISPLACEMENT;

import mcbot.aniruf.navigation.route.domain.RouteLandingParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Landing geometry shared by route packaging and execution.
 * Search-time {@link RouteSelection} validates a stricter minimum; these checks keep the arrival formulas.
 */
public final class RouteLanding {
    private RouteLanding() {}

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static boolean accepts(@InfoParam(ParamTag.GOAL) RouteLandingParam param) {
        var origin = param.getOrigin();
        var direction = param.getDirection();
        double radius = param.getRadius();
        var firstFeet = param.getFirstFeet();
        var point = param.getPoint();
        var fixedOrigin = origin == null ? firstFeet : origin;
        var delta = point.subtract(fixedOrigin).horizontal();
        double distance = delta.length();
        if (!contains(param) || !nearAnchor(param)) return false;
        double minimum = param.isReference() ? 0 : explorationMinimum(radius, param.getArrivalRadius());
        if (direction == null) return distance + EPSILON >= minimum;
        return delta.dot(direction) + EPSILON >= Math.max(minimum,
                distance * Math.cos(Math.toRadians(DIRECTION_HALF_ANGLE)));
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static boolean contains(@InfoParam(ParamTag.GOAL) RouteLandingParam param) {
        var origin = param.getOrigin();
        var direction = param.getDirection();
        var offset = param.getPoint().subtract(origin == null ? param.getFirstFeet() : origin).horizontal();
        return offset.length() <= param.getTravelRadius() + EPSILON
                && (direction == null || offset.dot(direction) >= -MAX_REVERSE_DISTANCE - EPSILON);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static boolean nearAnchor(@InfoParam(ParamTag.GOAL) RouteLandingParam param) {
        var anchor = param.getAnchor();
        if (anchor == null) return true;
        var point = param.getPoint();
        double radius = param.getRadius();
        var offset = point.subtract(anchor.getAnchor());
        double horizontal = offset.horizontal().length();
        return horizontal >= anchor.getMinAnchorDistance() - EPSILON && horizontal <= radius + EPSILON
                && Math.abs(offset.y()) <= anchor.getVerticalTolerance() + EPSILON;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static double explorationMinimum(@InfoParam(ParamTag.RANGE) double radius,
            @InfoParam(ParamTag.DISTANCE) double arrivalRadius) {
        return Math.max(MIN_EXPLORATION_DISPLACEMENT, radius / 2 - arrivalRadius);
    }
}
