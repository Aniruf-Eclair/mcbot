package mcbot.aniruf.navigation.route;

import static mcbot.aniruf.navigation.constant.ClearanceSamplingLimits.MAX_ELEVATION;
import static mcbot.aniruf.navigation.constant.NavigationLimits.DETOUR_MARGIN;
import static mcbot.aniruf.navigation.constant.NavigationLimits.MAX_DROP;
import static mcbot.aniruf.navigation.constant.NavigationLimits.MAX_EXPANDED;
import static mcbot.aniruf.navigation.constant.NavigationLimits.MAX_RADIUS;
import static mcbot.aniruf.navigation.route.constant.RouteSelectionLimits.DIRECTION_HALF_ANGLE;
import static mcbot.aniruf.navigation.route.constant.RouteSelectionLimits.MAX_REVERSE_DISTANCE;
import static mcbot.aniruf.navigation.route.constant.RouteSelectionLimits.MAX_SELECTION_COST_PER_BLOCK;

import mcbot.aniruf.navigation.constant.ClearanceSamplingLimits;
import mcbot.aniruf.navigation.route.domain.RouteDirection;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RouteRequestParam;
import mcbot.aniruf.navigation.route.domain.RouteRequestResult;
import mcbot.aniruf.navigation.route.domain.RouteSelectionParam;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Turns body and goal facts into one {@link RouteParam}, including relay selection. */
public final class RouteRequest {
    private RouteRequest() {}

    /** Exact private moves whose horizontal span or climb exceeds the sample are not searched. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static boolean rejectsRange(@InfoParam(ParamTag.GOAL) RouteRequestParam param) {
        double span = horizontalSpan(param);
        var target = param.getTarget();
        if (param.isPublicRequest() || param.getGoalRadius() != null || target == null) return false;
        return span > MAX_RADIUS || Math.abs(target.y() - param.getFeet().y()) > MAX_ELEVATION;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.INTENTION})
    public static RouteRequestResult begin(@InfoParam(ParamTag.GOAL) RouteRequestParam param) {
        var bounds = beginBounds(param);
        var request = new RouteParam(bounds, param.getTarget(), param.getInventory());
        request = decorate(request, param, param.getGoalRadius() == null && param.isPublicRequest());
        var target = param.getTarget();
        boolean relay = target != null && request.getSelection() != null;
        return new RouteRequestResult(request, relay);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.INTENTION})
    public static RouteParam prefetch(@InfoParam(ParamTag.GOAL) RouteRequestParam param) {
        var request = new RouteParam(prefetchBounds(param), param.getTarget(), param.getInventory());
        return decorate(request, param, true);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.INTENTION})
    private static RouteParam decorate(@InfoParam(ParamTag.GOAL) RouteParam request,
            @InfoParam(ParamTag.GOAL) RouteRequestParam param, @InfoParam(ParamTag.CONSTRAINT) boolean walkingLeg) {
        if (param.getGoalRadius() != null) {
            request.setSelection(selection(param));
            return request;
        }
        if (walkingLeg) return RouteQuery.walkingLeg(request, param.getBodyBox(), param.getArrivalRadius());
        return request;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.INTENTION})
    private static RouteSelectionParam selection(@InfoParam(ParamTag.GOAL) RouteRequestParam param) {
        double travel = param.getTravelRadius();
        double arrival = param.getArrivalRadius();
        double forward = param.getForwardAlongRequest() == null ? 0 : param.getForwardAlongRequest();
        double minimum = param.isReference()
                ? 0 : Math.max(RouteLanding.explorationMinimum(param.getGoalRadius(), arrival) + arrival, forward);
        var chosen = new RouteSelectionParam(travel, minimum, travel * MAX_SELECTION_COST_PER_BLOCK);
        var origin = param.getOrigin();
        chosen.setFrozenOrigin(origin == null ? param.getFirstFeet() : origin);
        chosen.setAnchor(param.getAnchor());
        var direction = param.getDirection();
        if (direction != null) {
            chosen.setDirection(new RouteDirection(direction, DIRECTION_HALF_ANGLE, MAX_REVERSE_DISTANCE));
        }
        return chosen;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static NavigationBounds beginBounds(@InfoParam(ParamTag.GOAL) RouteRequestParam param) {
        double span = horizontalSpan(param);
        var target = param.getTarget();
        var feet = param.getFeet();
        if (param.isPublicRequest() && target != null) {
            span = Math.max(span, Math.min(MAX_ELEVATION, Math.abs(target.y() - feet.y())));
        }
        int radius = (int) Math.min(MAX_RADIUS, Math.ceil(span) + DETOUR_MARGIN);
        var standing = param.getStandingHeight();
        if (standing != null && param.getGoalRadius() == null && target != null) {
            radius = ClearanceSamplingLimits.boundedRadius(radius, feet.y(), standing);
        }
        int vertical = standing == null ? 0 : MAX_ELEVATION;
        int drop = standing == null ? 0 : MAX_DROP;
        return new NavigationBounds(radius, vertical, drop, MAX_EXPANDED, param.isRequireWalkEnvelope());
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static NavigationBounds prefetchBounds(@InfoParam(ParamTag.GOAL) RouteRequestParam param) {
        boolean envelope = param.isRequireWalkEnvelope();
        if (param.getRetainedPolicy() == null) {
            return new NavigationBounds(16, MAX_ELEVATION, MAX_DROP, MAX_EXPANDED, envelope);
        }
        int radius = (int) Math.min(MAX_RADIUS,
                Math.ceil(param.getFeet().distanceTo(param.getTarget())) + DETOUR_MARGIN);
        return new NavigationBounds(radius, MAX_ELEVATION, MAX_DROP, MAX_EXPANDED, envelope);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static double horizontalSpan(@InfoParam(ParamTag.GOAL) RouteRequestParam param) {
        if (param.getGoalRadius() != null) return param.getTravelRadius();
        var target = param.getTarget();
        var feet = param.getFeet();
        return Math.max(Math.abs(target.x() - feet.x()), Math.abs(target.z() - feet.z()));
    }
}
