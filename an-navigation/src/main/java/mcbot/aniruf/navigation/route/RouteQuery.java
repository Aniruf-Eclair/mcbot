package mcbot.aniruf.navigation.route;

import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.route.constant.RouteActionLimits.RUNWAY;
import static mcbot.aniruf.navigation.route.enums.RouteRejectionStage.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.OUT_OF_RANGE;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.UNKNOWN;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QuerySampler;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.common.Search;
import mcbot.aniruf.navigation.cost.TravelCost;
import mcbot.aniruf.navigation.common.Targets;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.route.domain.RouteAnchor;
import mcbot.aniruf.navigation.route.domain.RouteApproach;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteRejection;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteSelectionParam;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.route.enums.RouteRejectionStage;
import mcbot.aniruf.navigation.terrain.TerrainSampler;
import mcbot.aniruf.navigation.terrain.domain.Sampling;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.Traversal;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

@RequiredArgsConstructor
public final class RouteQuery implements AnirufQuery<RouteParam, RouteResult> {
    private final TerrainSampler terrain;

    /** Keep exact feet whenever the entire body fits inside the sampled square, excluding its halo. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.INTENTION})
    public static RouteParam walkingLeg(@InfoParam(ParamTag.GOAL) RouteParam exact,
            @InfoParam(ParamTag.SUBJECT) Box3d body) {
        return walkingLeg(exact, body, 0);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.INTENTION})
    public static RouteParam walkingLeg(@InfoParam(ParamTag.GOAL) RouteParam exact,
            @InfoParam(ParamTag.SUBJECT) Box3d body, @InfoParam(ParamTag.DISTANCE) double minimumProgress) {
        var bounds = exact.getBounds();
        var target = exact.getTarget();
        var approach = new RouteApproach(target, minimumProgress);
        double radius = bounds.getRadius();
        double x = (body.minX() + body.maxX()) / 2, z = (body.minZ() + body.maxZ()) / 2;
        double dx = target.x() - x, dz = target.z() - z;
        double horiz = Math.hypot(dx, dz);
        double vertical = bounds.getVerticalRadius().doubleValue();
        boolean fitsHorizontally = body.minX() + dx >= Math.floor(x) - radius && body.maxX() + dx <= Math.floor(x) + radius + 1
                && body.minZ() + dz >= Math.floor(z) - radius && body.maxZ() + dz <= Math.floor(z) + radius + 1;
        double climb = Math.abs(target.y() - body.minY());
        boolean fitsVertically = climb <= vertical;
        // Prefer walking toward an aerial goal when horizontal progress dominates climb. Reserve
        // lifted relay selection for short reaches that must gain height inside the sample.
        if (fitsHorizontally && (fitsVertically || horiz > climb)) {
            exact.setRequireCentreSupport(true);
            exact.setApproach(approach);
            return exact;
        }
        // One ordinary search selects a reachable centre near the projected point, at its actual height.
        // Leave one cell of margin for rounding the projection and neighbouring alternatives.
        double anchorY = Math.max(body.minY() - vertical, Math.min(body.minY() + vertical, target.y()));
        var anchor = horiz <= EPSILON ? new Vec3d(x, anchorY, z)
                : new Vec3d(x + dx * (radius - 1) / horiz, anchorY, z + dz * (radius - 1) / horiz);
        var selection = new RouteSelectionParam(radius, 0., Double.MAX_VALUE);
        // Keep the straight probe unchanged. When a far bank's runway leaves this sample, the
        // same search can stop on the near bank and check the crossing on the next leg.
        var policy = exact.getPolicy();
        if (policy != null) ActionSearch.validate(policy);
        double tolerance = 1.5 + (policy != null && policy.getMaxGap() > 0 ? RUNWAY : 0);
        selection.setAnchor(new RouteAnchor(anchor, tolerance, bounds.getVerticalRadius().doubleValue(), 0.));
        var relay = new RouteParam(bounds, null, policy);
        relay.setSelection(selection);
        relay.setRequireCentreSupport(true);
        relay.setApproach(approach);
        return relay;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<RouteResult> prepare(@InfoParam(ParamTag.GOAL) RouteParam param) {
        var policy = param.getPolicy();
        var selection = param.getSelection();
        boolean requireCentre = param.isRequireCentreSupport();
        if (policy != null) ActionSearch.validate(policy);
        var approach = param.getApproach();
        if (approach != null) {
            Targets.require(approach.getTarget());
            var minimum = approach.getMinimumProgress();
            if (!requireCentre || minimum == null || !Double.isFinite(minimum) || minimum < 0) {
                throw new NavigationException("Expected a walking leg with finite nonnegative progress");
            }
        }
        if (selection != null) {
            if (param.getTarget() != null) {
                throw new NavigationException("A landing selection cannot specify an exact target");
            }
            var frozen = new RouteSelection(selection);
            if (requireCentre && selection.getAnchor() != null) {
                var relay = new RouteProbe(selection.getAnchor().getAnchor(), policy, true, frozen, approach);
                return terrain.prepare(param.getBounds(), relay, RouteQuery::samplingBudget);
            }
            return terrain.prepare(param.getBounds(), snapshot -> select(snapshot, frozen, requireCentre, policy),
                    RouteQuery::samplingBudget);
        }
        Vec3d target = Targets.require(param.getTarget());
        return terrain.prepare(param.getBounds(), new RouteProbe(target, policy, requireCentre, null, approach),
                RouteQuery::samplingBudget);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    static RouteResult route(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target) {
        var search = Search.aStar(snapshot, target);
        if (search.startObstruction() != null) {
            return rejectEndpoint(snapshot, START, search.startObstruction());
        }
        if (search.goalObstruction(0) != null) {
            return rejectEndpoint(snapshot, GOAL, search.goalObstruction(0));
        }
        int goal = search.target(0);
        if (!search.reached(goal)) {
            return rejectSearch(snapshot, search.status(), search.expanded(), search.frontierBlocked());
        }
        return reached(snapshot, search, goal);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    static RouteResult select(
            @InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot, RouteSelection selection,
            @InfoParam(ParamTag.CONSTRAINT) boolean requireCentre, @InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy) {
        var search = landing(snapshot, selection, requireCentre ? new Clearance(snapshot) : null, policy, null);
        if (search.startObstruction() != null) {
            return rejectEndpoint(snapshot, START, search.startObstruction());
        }
        int goal = search.selected();
        if (goal >= 0) return reached(snapshot, search, goal);
        var status = search.status();
        var failure = rejectSearch(snapshot, status == COMPLETE ? UNREACHABLE : status,
                search.expanded(), search.frontierBlocked());
        if (policy == null || policy.getBlockBudget() == 0 || status == BUDGET_EXHAUSTED) return failure;
        return new ActionSearch(snapshot, null, policy, search.surfaces(), selection).extend(search, null, failure);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static Search landing(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam(ParamTag.GOAL) RouteSelection selection, Clearance check,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy, @InfoParam(ParamTag.GOAL) RouteApproach approach) {
        var start = snapshot.getSampling().getStart();
        var origin = selection.origin(start);
        double window = verticalWindow(snapshot);
        double limit = approach == null ? 0 : TravelCost.approachRemaining(origin, approach.getTarget(), start, window)
                - approach.getMinimumProgress();
        var surfaceSeeds = approach == null || selection.surfaceSeed() == null ? List.<Vec3d>of()
                : List.of(selection.surfaceSeed());
        return Search.firstLanding(snapshot, selection.maxCost,
                feet -> selection.contains(origin, feet), feet -> selection.accepts(origin, feet)
                        && (approach == null || TravelCost.approachRemaining(feet, approach.getTarget(), start, window) < limit)
                        && (check == null || check.walk(feet, feet) == null),
                policy == null || policy.getMaxGap() == 0 ? null : grid -> new ActionEdges(snapshot, grid, policy),
                surfaceSeeds);
    }

    /** Only a full snapshot can rule out a better route beyond the straight and local probes. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    static RouteResult walking(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam(ParamTag.GOAL) RouteApproach approach, @InfoParam(ParamTag.GOAL) RouteSelection relay,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy) {
        var target = approach.getTarget();
        var start = snapshot.getSampling().getStart();
        var check = new Clearance(snapshot);
        var obstruction = check.walk(target, target);
        if (obstruction == Obstruction.OUTSIDE) return rejectEndpoint(snapshot, GOAL, obstruction);
        boolean local = relay == null && Math.abs(target.y() - start.y()) <= snapshot.getBounds().getVerticalRadius();
        boolean exact = local && obstruction == null;
        var search = relay != null ? landing(snapshot, relay, check, policy, approach)
                : Search.walking(snapshot, exact ? target : null,
                        policy == null ? null : grid -> new ActionEdges(snapshot, grid, policy));
        if (search.startObstruction() != null) return rejectEndpoint(snapshot, START, search.startObstruction());
        if (exact && search.reached(search.target(0))) return reached(snapshot, search, search.target(0));
        var status = search.status();
        if (status == BUDGET_EXHAUSTED) {
            return rejectSearch(snapshot, status, search.expanded(), search.frontierBlocked());
        }
        // Reuse settled paths only. Never promote an unexpanded neighbour or search per candidate.
        double window = verticalWindow(snapshot);
        double climbDelta = target.y() - start.y();
        boolean aerialTrip = relay == null && climbDelta > window + EPSILON;
        double best = walkingProgress(start, target, start, window, aerialTrip) - approach.getMinimumProgress();
        int closest = -1;
        for (int i = 1; i < search.expanded(); i++) {
            int node = search.at(i);
            var feet = search.feet(node);
            if (check.walk(feet, feet) != null) continue;
            double remaining = walkingProgress(feet, target, start, window, aerialTrip);
            if (remaining < best) {
                closest = node;
                best = remaining;
            }
        }
        RouteResult fallback;
        if (closest >= 0) fallback = reached(snapshot, search, closest);
        else if (local && obstruction != null) {
            fallback = rejectEndpoint(snapshot, GOAL, obstruction, search.expanded(), search.frontierBlocked());
        } else fallback = rejectSearch(snapshot, status == INSUFFICIENT_DATA ? status : UNREACHABLE,
                    search.expanded(), search.frontierBlocked());
        if (policy == null || policy.getBlockBudget() == 0 || search.selected() >= 0
                || local && obstruction == UNKNOWN) return fallback;
        return new ActionSearch(snapshot, exact ? target : null, policy, search.surfaces(), relay)
                .extend(search, approach, fallback);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static double verticalWindow(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot) {
        return snapshot.getBounds().getVerticalRadius().doubleValue();
    }

    /**
     * Closest-landing score for an approach leg. Relay landings keep {@link TravelCost#approachRemaining}
     * so flat cells cannot beat a nearer cave. Aerial public trips may still walk level under the goal.
     */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static double walkingProgress(@InfoParam(ParamTag.POSITION) Vec3d feet,
            @InfoParam(ParamTag.GOAL) Vec3d target, @InfoParam(ParamTag.POSITION) Vec3d legStart,
            @InfoParam(ParamTag.RANGE) double verticalWindow, @InfoParam(ParamTag.CONSTRAINT) boolean aerialTrip) {
        if (!aerialTrip) return TravelCost.approachRemaining(feet, target, legStart, verticalWindow);
        if (feet.y() < legStart.y() - EPSILON) return Double.POSITIVE_INFINITY;
        if (feet.y() <= legStart.y() + EPSILON) return TravelCost.estimate(feet, target);
        return TravelCost.approachRemaining(feet, target, legStart, verticalWindow);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private static RouteResult reached(
            @InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot, Search search, @InfoParam(ParamTag.GOAL) int goal) {
        var steps = new ArrayList<RouteStep>();
        for (int node = goal; search.parent(node) >= 0; node = search.parent(node)) {
            steps.add(new RouteStep(search.feet(search.parent(node)), search.feet(node), search.movement(node)));
        }
        Collections.reverse(steps);
        return new RouteResult(snapshot.getSampling(), REACHED, search.expanded(), search.frontierBlocked(),
                search.cost(goal), List.copyOf(steps), simplify(steps, snapshot), search.feet(goal), null);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    static RouteResult rejectEndpoint(
            @InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam(ParamTag.STATUS) RouteRejectionStage stage,
            @InfoParam(ParamTag.REASON) Obstruction reason) {
        return rejectEndpoint(snapshot, stage, reason, 0, Set.of());
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private static RouteResult rejectEndpoint(
            @InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam(ParamTag.STATUS) RouteRejectionStage stage,
            @InfoParam(ParamTag.REASON) Obstruction reason,
            @InfoParam(ParamTag.QUANTITY) int expanded,
            @InfoParam(ParamTag.OBSTRUCTION) Set<Obstruction> blocked) {
        var status = reason == UNKNOWN || reason == OUT_OF_RANGE ? INSUFFICIENT_DATA : UNREACHABLE;
        return new RouteResult(snapshot.getSampling(), status, expanded, blocked, null, List.of(), List.of(), null,
                new RouteRejection(stage, reason));
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    static RouteResult rejectSearch(
            @InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam(ParamTag.STATUS) SearchStatus status,
            @InfoParam(ParamTag.QUANTITY) int expanded,
            @InfoParam(ParamTag.OBSTRUCTION) Set<Obstruction> blocked) {
        var reason = status == INSUFFICIENT_DATA ? UNKNOWN : null;
        return new RouteResult(snapshot.getSampling(), status, expanded, blocked, null, List.of(), List.of(), null,
                new RouteRejection(SEARCH, reason));
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private static RouteResult samplingBudget(@InfoParam(ParamTag.LIMITATION) Sampling sampling) {
        return new RouteResult(sampling, BUDGET_EXHAUSTED, 0, Set.of(), null, List.of(), List.of(), null,
                new RouteRejection(SAMPLING, null));
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    public static List<RouteStep> simplify(@InfoParam(ParamTag.TRAJECTORY) List<RouteStep> steps,
            @InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot) {
        return RoutePathSimplify.simplify(steps, snapshot);
    }
}
