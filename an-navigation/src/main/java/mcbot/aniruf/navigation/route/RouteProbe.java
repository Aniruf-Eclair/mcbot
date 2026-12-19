package mcbot.aniruf.navigation.route;

import static mcbot.aniruf.navigation.constant.NavigationLimits.ROUTE_MARGIN;
import static mcbot.aniruf.navigation.enums.SearchStatus.REACHED;
import static mcbot.aniruf.navigation.route.constant.RouteActionLimits.RUNWAY;
import static mcbot.aniruf.navigation.route.enums.RouteRejectionStage.GOAL;
import static mcbot.aniruf.navigation.route.enums.RouteRejectionStage.START;
import static mcbot.aniruf.navigation.traversal.enums.Movement.WALK;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.cost.TravelCost;
import mcbot.aniruf.navigation.route.domain.RouteApproach;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.terrain.TerrainProbe;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

/** A probe can certify an exact route or a viable relay, never a failure. */
@Slf4j
@RequiredArgsConstructor
final class RouteProbe implements TerrainProbe<RouteResult> {
    @InfoParam({ParamTag.GOAL, ParamTag.POSITION})
    private final Vec3d goal;
    @InfoParam(ParamTag.CONSTRAINT)
    private final RoutePolicy policy;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean requireCentre;
    @InfoParam(ParamTag.GOAL)
    private final RouteSelection relay;
    @InfoParam(ParamTag.GOAL)
    private final RouteApproach approach;

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    @Override public Vec3d target() { return goal; }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    @Override public RouteResult calculate(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot) {
        var route = approach == null ? search(snapshot, policy) : RouteQuery.walking(snapshot, approach, relay, policy);
        trace("full", route, route.getStatus() == REACHED, null);
        return route;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private RouteResult search(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy probePolicy) {
        if (relay != null) return RouteQuery.select(snapshot, relay, true, probePolicy);
        if (requireCentre) {
            var clearance = new Clearance(snapshot);
            var rejection = clearance.walk(goal, goal);
            if (rejection != null) {
                var start = clearance.stand(snapshot.getSampling().getStart());
                return start == null ? RouteQuery.rejectEndpoint(snapshot, GOAL, rejection)
                        : RouteQuery.rejectEndpoint(snapshot, START, start);
            }
        }
        return probePolicy == null ? RouteQuery.route(snapshot, goal) : new ActionSearch(snapshot, goal, probePolicy).find();
    }

    /** A straight, level chain attains the horizontal lower bound. Check at most MAX_RADIUS edges. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    @Override public Optional<RouteResult> direct(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot) {
        var start = snapshot.getSampling().getStart();
        if (goal.y() != start.y()) return decline(snapshot, "height_change");
        if (relay != null && approach != null && !validRelay(snapshot, goal)) return decline(snapshot, "outside_trip");
        if (relay != null && (!relay.contains(start, goal) || !relay.accepts(start, goal)
                || start.distanceTo(goal) > relay.maxCost)) return decline(snapshot, "outside_relay");
        double x = Math.floor(start.x()), z = Math.floor(start.z());
        double dx = Math.floor(goal.x()) - x, dz = Math.floor(goal.z()) - z;
        int length = (int) Math.max(Math.abs(dx), Math.abs(dz));
        if (length == 0 && !start.equals(goal)) length = 1;
        if (length > 1 && (!aligned(start, dx, dz) || !aligned(goal, dx, dz))) return decline(snapshot, "unaligned");
        if (length + 1 > snapshot.getBounds().getMaxExpanded()) return decline(snapshot, "expansion_limit");
        var clearance = new Clearance(snapshot);
        var blocked = clearance.stand(start);
        if (blocked == null) blocked = clearance.walk(start, goal);
        if (blocked != null) return decline(snapshot, blocked.name());
        var steps = new ArrayList<RouteStep>(length);
        var from = start;
        double cost = 0;
        for (int i = 1; i <= length; i++) {
            var to = i == length ? goal
                    : new Vec3d(x + .5 + i * Math.signum(dx), start.y(), z + .5 + i * Math.signum(dz));
            blocked = clearance.stand(to);
            if (blocked != null) return decline(snapshot, blocked.name());
            steps.add(new RouteStep(from, to, WALK));
            cost += policy == null || relay != null ? TravelCost.edge(from, to, WALK)
                    : TravelCost.route(from, to, WALK, 0, policy);
            from = to;
        }
        var path = length == 0 ? List.<RouteStep>of() : List.of(new RouteStep(start, goal, WALK));
        var route = new RouteResult(snapshot.getSampling(), REACHED, length + 1,
                Set.of(), cost, List.copyOf(steps), path, goal, null);
        trace("direct", route, true, null);
        return Optional.of(route);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private static Optional<RouteResult> decline(
            @InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot, @InfoParam(ParamTag.REASON) String reason) {
        log.debug("walk event=probe first_tick={} stage=direct status=INCONCLUSIVE cost=- accepted=false reason={}",
                snapshot.getSampling().getFirstTick(), reason);
        return Optional.empty();
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private static void trace(
            @InfoParam(ParamTag.STATUS) String stage,
            @InfoParam(ParamTag.TRAJECTORY) RouteResult route, boolean accepted, Double outsideBound) {
        var rejection = route.getRejection();
        var reason = accepted ? "-" : rejection == null ? "above_outside_bound" : rejection;
        log.debug("walk event=probe first_tick={} stage={} status={} cost={} accepted={} reason={} outside_bound={}",
                route.getSampling().getFirstTick(), stage, route.getStatus(), route.getCost() == null ? "-" : route.getCost(),
                accepted, reason, outsideBound == null ? "-" : outsideBound);
    }

    /** Exact feet may lie anywhere along the centre line through the intermediate grid nodes. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private static boolean aligned(@InfoParam(ParamTag.POSITION) Vec3d feet, double dx, double dz) {
        if (dx != 0 && dz != 0 && Math.abs(dx) != Math.abs(dz)) return false;
        double x = feet.x() - Math.floor(feet.x()) - .5;
        double z = feet.z() - Math.floor(feet.z()) - .5;
        return x * Math.signum(dz) == z * Math.signum(dx);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    @Override public Optional<RouteResult> local(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot) {
        // A cropped probe cannot rule out a natural detour for a public trip.
        var probePolicy = (approach != null || relay != null) && policy != null && policy.getBlockBudget() > 0
                ? new RoutePolicy(policy.getMaxGap(), 0, policy.getMaterialCost(), policy.getGapPenalty()) : policy;
        var route = search(snapshot, probePolicy);
        if (route.getStatus() != REACHED || relay != null && approach != null
                && !validRelay(snapshot, route.getSelectedTarget())) {
            trace("local", route, false, null);
            return Optional.empty();
        }
        double outsideBound = outsideCost(snapshot.getSampling().getStart());
        boolean tooCostly = route.getCost() > outsideBound;
        trace("local", route, !tooCostly, outsideBound);
        if (tooCostly) return Optional.empty();
        // A local probe only runs when every sampled cell is known. Its UNKNOWN frontier
        // comes from synthetic columns and must not appear as missing world data.
        var blocked = new HashSet<>(route.getBlocked());
        blocked.remove(Obstruction.UNKNOWN);
        return Optional.of(new RouteResult(route.getSampling(), REACHED, route.getExpanded(),
                Set.copyOf(blocked), route.getCost(), route.getSteps(), route.getSimplified(),
                route.getSelectedTarget(), null));
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private boolean validRelay(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam(ParamTag.POSITION) Vec3d landing) {
        var start = snapshot.getSampling().getStart();
        var target = approach.getTarget();
        double window = snapshot.getBounds().getVerticalRadius().doubleValue();
        return TravelCost.approachRemaining(landing, target, start, window) + approach.getMinimumProgress()
                < TravelCost.approachRemaining(start, target, start, window)
                && new Clearance(snapshot).stand(target) != Obstruction.OUTSIDE;
    }

    /**
     * Every edge inside the rectangle minus its one-column halo has complete observations.
     * An omitted path must reach a centre on the outer ring or beyond. Reflect the goal
     * across that ring to bound the round trip. Clipped faces have no further legal nodes.
     * A parkour runway may leave two cells earlier, but that route pays at least one takeoff.
     */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private double outsideCost(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d start) {
        double margin = ROUTE_MARGIN - Math.max(offset(start), offset(goal));
        double distance = viaRing(start, margin);
        if (policy == null) return distance;
        double normal = TravelCost.horizontal(distance, false);
        if (policy.getMaxGap() > 0) {
            double parkour = viaRing(start, Math.max(0, margin - RUNWAY));
            normal = Math.min(normal, TravelCost.horizontal(parkour, true));
        }
        return relay == null ? normal : normal / TravelCost.horizontal(1, false);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private double viaRing(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d start, double margin) {
        double x = Math.abs(goal.x() - start.x()), z = Math.abs(goal.z() - start.z());
        return Math.min(Math.hypot(x + 2 * margin, z), Math.hypot(x, z + 2 * margin));
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private static double offset(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        return Math.max(Math.abs(feet.x() - Math.floor(feet.x()) - .5),
                Math.abs(feet.z() - Math.floor(feet.z()) - .5));
    }
}
