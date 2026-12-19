package mcbot.aniruf.navigation.route;

import static mcbot.aniruf.navigation.constant.NavigationLimits.*;
import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.route.constant.RouteActionLimits.MAX_GAP;
import static mcbot.aniruf.navigation.route.constant.RouteActionLimits.RUNWAY;
import static mcbot.aniruf.navigation.route.enums.RouteRejectionStage.GOAL;
import static mcbot.aniruf.navigation.route.enums.RouteRejectionStage.START;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.common.Search;
import mcbot.aniruf.navigation.cost.TravelCost;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.route.domain.RouteApproach;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.surface.SurfaceGrid;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.Traversal;
import mcbot.aniruf.navigation.traversal.enums.Movement;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

/** Sparse cost/material frontiers for an exact target, a constrained landing or a trip relay. */
final class ActionSearch {
    private static final int MAX_BLOCKS = 64;

    @RequiredArgsConstructor
    private static final class Label {
        @InfoParam(ParamTag.IDENTITY)
        final int id;
        final int[] edits;
        @InfoParam(ParamTag.COST)
        final double cost;
        final double score;
        final int serial;
        @InfoParam(ParamTag.RELATION)
        final Label parent;
        @InfoParam(ParamTag.CATEGORY)
        final Movement finish;
        final int placed;
        @InfoParam(ParamTag.CURRENT)
        Label next;
        boolean superseded;
    }

    @InfoParam(ParamTag.EVIDENCE)
    private final TerrainSnapshot terrain;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d target;
    @InfoParam(ParamTag.CONSTRAINT)
    private final RoutePolicy policy;
    @InfoParam(ParamTag.EVIDENCE)
    private final SurfaceGrid grid;
    private final ActionEdges edges;
    @InfoParam(ParamTag.GOAL)
    private final RouteSelection selection;
    @InfoParam(ParamTag.ORIGIN)
    private final Vec3d origin;
    private final Label[] frontier;
    private final PriorityQueue<Label> open = new PriorityQueue<>(Comparator.comparingDouble((Label a) -> a.score)
            .thenComparingInt(a -> a.edits.length).thenComparingInt(a -> a.serial));
    @InfoParam(ParamTag.QUANTITY)
    private int expanded;
    private int serial;

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    static void validate(@InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy) {
        if (policy.getMaxGap() == null || policy.getMaxGap() < 0 || policy.getMaxGap() > MAX_GAP
                || policy.getBlockBudget() == null || policy.getBlockBudget() < 0 || policy.getBlockBudget() > MAX_BLOCKS
                || !validCost(policy.getMaterialCost()) || !validCost(policy.getGapPenalty())) {
            throw new NavigationException("Expected gap 0.." + MAX_GAP + ", budget 0..64 and finite nonnegative route costs");
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static boolean validCost(@InfoParam(ParamTag.COST) Double cost) {
        return cost != null && Double.isFinite(cost) && cost >= 0;
    }

    ActionSearch(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy) {
        this(terrain, target, policy, new SurfaceGrid(terrain, List.of(target)), null);
    }

    ActionSearch(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy,
            @InfoParam(ParamTag.EVIDENCE) SurfaceGrid grid, @InfoParam(ParamTag.GOAL) RouteSelection selection) {
        this.terrain = terrain;
        this.target = target;
        this.policy = policy;
        this.grid = grid;
        this.selection = selection;
        origin = selection == null ? null : selection.origin(terrain.getSampling().getStart());
        edges = new ActionEdges(terrain, grid, policy);
        frontier = new Label[grid.size()];
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    RouteResult find() {
        var start = terrain.getSampling().getStart();
        int first = grid.find(start);
        if (first < 0) return RouteQuery.rejectEndpoint(terrain, START, grid.rejection(start));
        int goal = grid.find(target);
        if (goal < 0) return RouteQuery.rejectEndpoint(terrain, GOAL, grid.rejection(target));
        frontier[first] = new Label(first, new int[0], 0, 0, serial++, null, null, 0);
        open.add(frontier[first]);
        return expand(goal, null, null);
    }

    /** Extend a completed no-build search. Keep its parents, costs, surfaces and expansion budget. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    RouteResult extend(@InfoParam(ParamTag.EVIDENCE) Search natural, @InfoParam(ParamTag.GOAL) RouteApproach approach,
            @InfoParam(ParamTag.RESULT) RouteResult fallback) {
        expanded = natural.expanded();
        var noEdits = new int[0];
        for (int i = 0; i < expanded; i++) {
            int id = natural.at(i);
            int parent = natural.parent(id);
            frontier[id] = new Label(id, noEdits, natural.cost(id), 0, serial++,
                    parent < 0 ? null : frontier[parent], natural.movement(id), 0);
        }
        for (int i = 0; i < expanded; i++) {
            NavigationException.checkInterrupted();
            var base = frontier[natural.at(i)];
            edges.construction(base.id, policy.getBlockBudget(), (id, finish, placed) -> {
                if (!natural.reached(id)) offer(base, id, finish, placed);
            });
        }
        return expand(target == null ? -1 : grid.find(target), approach, fallback);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private RouteResult expand(@InfoParam(ParamTag.IDENTITY) int goal, @InfoParam(ParamTag.GOAL) RouteApproach approach,
            @InfoParam(ParamTag.RESULT) RouteResult fallback) {
        var check = fallback == null ? null : new Clearance(terrain);
        Label closest = null;
        double best = Double.POSITIVE_INFINITY;
        var legStart = terrain.getSampling().getStart();
        double window = terrain.getBounds().getVerticalRadius().doubleValue();
        if (approach != null) {
            var previous = fallback.getSelectedTarget() == null ? legStart : fallback.getSelectedTarget();
            best = TravelCost.approachRemaining(previous, approach.getTarget(), legStart, window)
                    - approach.getMinimumProgress();
        }
        while (!open.isEmpty()) {
            NavigationException.checkInterrupted();
            Label current = open.remove();
            if (current.superseded) continue;
            if (expanded >= terrain.getBounds().getMaxExpanded()) {
                if (fallback != null && fallback.getStatus() == REACHED) return fallback;
                return RouteQuery.rejectSearch(terrain, BUDGET_EXHAUSTED, expanded, edges.blocked());
            }
            expanded++;
            if (current.id == goal) return reached(current);
            var feet = grid.feet(current.id);
            if (check == null || check.walk(feet, feet) != null) {
                edges.visit(current.id, policy.getBlockBudget() - current.edits.length,
                        (id, finish, placed) -> offer(current, id, finish, placed));
                continue;
            }
            if (approach == null) {
                if (selection != null && selection.accepts(origin, feet)) return reached(current);
            } else {
                double distance = TravelCost.approachRemaining(feet, approach.getTarget(), legStart, window);
                if (distance < best) {
                    if (selection != null && selection.accepts(origin, feet)) return reached(current);
                    best = distance;
                    closest = current;
                }
            }
            edges.visit(current.id, policy.getBlockBudget() - current.edits.length,
                    (id, finish, placed) -> offer(current, id, finish, placed));
        }
        if (closest != null) return reached(closest);
        if (fallback != null) return fallback;
        Set<Obstruction> blocked = edges.blocked();
        return RouteQuery.rejectSearch(terrain, blocked.contains(UNKNOWN) ? INSUFFICIENT_DATA : UNREACHABLE,
                expanded, blocked);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void offer(@InfoParam(ParamTag.RELATION) Label parent,
            @InfoParam(ParamTag.IDENTITY) int id, @InfoParam(ParamTag.CATEGORY) Movement finish, int placed) {
        Vec3d from = grid.feet(parent.id), to = grid.feet(id);
        if (selection != null && !selection.contains(origin, to)) return;
        double edge = TravelCost.route(from, to, finish, placed, policy);
        if (selection != null) {
            edge = placed > 0 || finish == PARKOUR ? edge / TravelCost.horizontal(1, false)
                    : TravelCost.edge(from, to, finish);
        }
        double cost = parent.cost + edge;
        if (selection != null && cost > selection.maxCost) return;
        if (!Double.isFinite(cost)) return;
        if (parent.edits.length > 0 && conflicts(parent.edits, from, to, placed, finish)) return;
        int[] edits = placed == 0 ? parent.edits : build(parent.edits, from, to, placed);
        // Spending less is insufficient if the two paths left different obstacles behind.
        for (Label other = frontier[id]; other != null; other = other.next) {
            if (other.cost <= cost && subset(other.edits, edits)) return;
        }
        Label label = new Label(id, edits, cost, cost + (target == null ? 0 : TravelCost.remaining(to, target)), serial++,
                parent, finish, placed);
        Label tail = label;
        for (Label other = frontier[id]; other != null; other = other.next) {
            if (cost <= other.cost && subset(edits, other.edits)) other.superseded = true;
            else {
                tail.next = other;
                tail = other;
            }
        }
        tail.next = null;
        frontier[id] = label;
        open.add(label);
    }

    /** Sorted snapshot-local cell indices, shared across every non-building continuation. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private int[] build(@InfoParam(ParamTag.PREVIOUS) int[] previous,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to, int placed) {
        int[] updated = Arrays.copyOf(previous, previous.length + placed);
        var min = terrain.getMin();
        int side = terrain.getSide();
        Vec3d increment = unit(from, to);
        for (int i = 1; i <= placed; i++) {
            int x = (int) Math.floor(from.x()) + i * (int) increment.x() - min.x();
            int z = (int) Math.floor(from.z()) + i * (int) increment.z() - min.z();
            int y = (int) from.y() + i * (int) increment.y() - 1 - min.y();
            updated[previous.length + i - 1] = (y * side + z) * side + x;
        }
        Arrays.sort(updated);
        return updated;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static boolean subset(int[] a, int[] b) {
        if (a == b || a.length == 0) return true;
        if (a.length > b.length) return false;
        int j = 0;
        for (int cell : a) {
            while (j < b.length && b[j] < cell) j++;
            if (j >= b.length || b[j++] != cell) return false;
        }
        return true;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static Vec3d unit(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to) {
        return from.y() == to.y()
                ? new Vec3d(Math.signum(to.x() - from.x()), 0, Math.signum(to.z() - from.z()))
                : new Vec3d(0, 1, 0);
    }

    /**
     * New supports do not expand the sampled graph. Conservatively reject a later sweep or
     * placement overlapping any of them, including a return through a previously raised pillar.
     */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private boolean conflicts(int[] edits,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to, int placed,
            @InfoParam(ParamTag.CATEGORY) Movement finish) {
        Box3d body = terrain.getBody();
        double x = (body.maxX() - body.minX()) / 2, z = (body.maxZ() - body.minZ()) / 2;
        if (placed > 0) x = z = .5;
        double bottom = Math.min(from.y(), to.y()) - (placed > 0 && from.y() == to.y() ? 1 : 0);
        double top = Math.max(from.y(), to.y()) + body.maxY() - body.minY()
                + (placed > 0 || finish == JUMP || finish == PARKOUR ? JUMP_APEX : 0);
        if (finish == PARKOUR) {
            Vec3d direction = unit(from, to);
            from = from.subtract(direction.scale(Math.max(0, RUNWAY - placed)));
            to = to.add(direction.scale(RUNWAY));
        }
        var min = terrain.getMin();
        int side = terrain.getSide();
        for (int cell : edits) {
            int y = cell / (side * side) + min.y();
            if (y >= top || y + 1 <= bottom) continue;
            int left = cell % side + min.x();
            int front = cell / side % side + min.z();
            if (left < Math.max(from.x(), to.x()) + x && left + 1 > Math.min(from.x(), to.x()) - x
                    && front < Math.max(from.z(), to.z()) + z && front + 1 > Math.min(from.z(), to.z()) - z) return true;
        }
        return false;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private RouteResult reached(@InfoParam(ParamTag.GOAL) Label goal) {
        var steps = new ArrayList<RouteStep>();
        for (Label p = goal; p.parent != null; p = p.parent) {
            NavigationException.checkInterrupted();
            Vec3d from = grid.feet(p.parent.id), to = grid.feet(p.id);
            boolean bridge = from.y() == to.y();
            Vec3d unit = unit(from, to);
            Vec3d launch = p.placed == 0 ? from : from.add(unit.scale(p.placed));
            steps.add(new RouteStep(launch, to, p.finish));
            for (int i = p.placed; i > 0; i--) {
                Vec3d previous = from.add(unit.scale(i - 1));
                steps.add(new RouteStep(previous, launch, bridge ? BRIDGE : PILLAR));
                launch = previous;
            }
        }
        Collections.reverse(steps);
        return new RouteResult(terrain.getSampling(), REACHED, expanded, edges.blocked(), goal.cost,
                List.copyOf(steps), RouteQuery.simplify(steps, terrain), grid.feet(goal.id), null);
    }
}
