package mcbot.aniruf.navigation.cost;

import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.traversal.enums.Movement;

public final class TravelCost {
    private static final double WALK_TICKS = 4.65;
    private static final double PLACE_TICKS = 16;
    private static final double GAP_TAKEOFF = 12;
    private static final double BRIDGE_SETUP = 5;

    private TravelCost() {}

    /** Every edge costs at least its Euclidean displacement, so this is consistent for A*. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static double estimate(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to) {
        double x = to.x() - from.x();
        double y = to.y() - from.y();
        double z = to.z() - from.z();
        return Math.sqrt(x * x + y * y + z * z);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static double edge(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to,
            @InfoParam(ParamTag.CATEGORY) Movement movement) {
        return estimate(from, to) + switch (movement) {
            case WALK, STEP_UP, STEP_DOWN -> 0;
            case JUMP -> 1;
            case DROP -> (from.y() - to.y()) / 2;
            case PARKOUR -> GAP_TAKEOFF / WALK_TICKS;
            case BRIDGE, PILLAR -> PLACE_TICKS / WALK_TICKS - 1;
        };
    }

    /** Time estimate plus explicit preferences, charged once per transition back to natural ground. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static double route(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to,
            @InfoParam(ParamTag.CATEGORY) Movement finish, int placed,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy) {
        boolean bridge = placed > 0 && from.y() == to.y();
        double distance = Math.hypot(to.x() - from.x(), to.z() - from.z()) - (bridge ? placed : 0);
        double cost = (bridge ? BRIDGE_SETUP : 0) + placed * (PLACE_TICKS + policy.getMaterialCost());
        double travel = WALK_TICKS * distance;
        return cost + switch (finish) {
            case PARKOUR -> travel + GAP_TAKEOFF + (distance - 1) * policy.getGapPenalty();
            case JUMP -> travel + 10;
            case DROP -> travel + 4;
            case WALK -> placed > 0 && !bridge ? 6 : travel;
            case STEP_UP, STEP_DOWN -> travel + Math.abs(to.y() - from.y());
            case BRIDGE, PILLAR -> 0; // The prefix was already charged above.
        };
    }

    /** Horizontal only: a step may change height for almost no additional effort. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.PROGRESS})
    public static double remaining(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.GOAL, ParamTag.POSITION}) Vec3d goal) {
        return horizontal(Math.hypot(from.x() - goal.x(), from.z() - goal.z()), false);
    }

    /**
     * Closest-landing progress for a walking leg (lower is better).
     * Level and downhill goals stay on {@link #estimate}. An uphill goal is horizontal
     * distance plus remaining climb. A landing below {@code legStart} is not progress.
     * When the climb exceeds {@code verticalWindow}, neither is a landing that stays
     * at the starting height: this sample cannot finish by walking flat.
     */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.PROGRESS})
    public static double approachRemaining(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d feet,
            @InfoParam({ParamTag.GOAL, ParamTag.POSITION}) Vec3d goal,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d legStart,
            @InfoParam(ParamTag.RANGE) double verticalWindow) {
        if (goal.y() <= legStart.y() + EPSILON) return estimate(feet, goal);
        if (feet.y() < legStart.y() - EPSILON) return Double.POSITIVE_INFINITY;
        double climb = goal.y() - legStart.y();
        if (climb > verticalWindow + EPSILON && feet.y() <= legStart.y() + EPSILON) {
            return Double.POSITIVE_INFINITY;
        }
        return Math.hypot(goal.x() - feet.x(), goal.z() - feet.z()) + Math.max(0, goal.y() - feet.y());
    }

    /** Minimum policy cost for a path covering this much horizontal distance. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static double horizontal(@InfoParam(ParamTag.DISTANCE) double distance, boolean includesParkour) {
        return WALK_TICKS * distance + (includesParkour ? GAP_TAKEOFF : 0);
    }
}
