package mcbot.aniruf.navigation.common;

import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.WALK;

import java.util.Arrays;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.cost.TravelCost;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.surface.SurfaceGrid;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.Traversal;
import mcbot.aniruf.navigation.traversal.enums.Movement;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

/** A single search owns its surface index and primitive state. Each node expands at most once. */
public final class Search {
    /** Optional, verified gap edges on this very grid. No inventory state enters the selection frontier. */
    public interface GapJumps {
        @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
        void visit(@InfoParam(ParamTag.IDENTITY) int node, IntConsumer landing);
        @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
        double routeCost(@InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to,
                @InfoParam(ParamTag.CATEGORY) Movement movement);
        @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
        Set<Obstruction> blocked();
    }

    @InfoParam(ParamTag.EVIDENCE)
    private final SurfaceGrid grid;
    private final Traversal traversal;
    private final TerrainSnapshot terrain;
    @InfoParam(ParamTag.CONSTRAINT)
    private final int limit;
    private final int start;
    private final int[] order;
    @InfoParam(ParamTag.COST)
    private final double[] cost;
    @InfoParam(ParamTag.RELATION)
    private final int[] parent;
    @InfoParam(ParamTag.CATEGORY)
    private final Movement[] movement;
    private final boolean[] settled;
    @InfoParam(ParamTag.TARGET)
    private final int[] targets;
    private final Obstruction invalidStart;
    private final Obstruction[] invalidGoals;
    private final BitSet unknownApproaches = new BitSet();
    @InfoParam(ParamTag.POSITION)
    private Predicate<Vec3d> within;
    @InfoParam(ParamTag.COST)
    private double maxCost = Double.POSITIVE_INFINITY;
    private GapJumps jumps;
    @InfoParam(ParamTag.CONSTRAINT)
    private boolean tickCosts;
    private int selected = -1;
    private boolean unknownFrontierEdge;
    private int discovered;
    @InfoParam(ParamTag.QUANTITY)
    private int expanded;
    private boolean exhausted;
    @InfoParam(ParamTag.POSITION)
    private Vec3d preferLanding;

    private Search(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.GOAL, ParamTag.POSITION}) List<Vec3d> goals) {
        this(terrain, goals, List.of());
    }

    private Search(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.GOAL, ParamTag.POSITION}) List<Vec3d> goals,
            @InfoParam({ParamTag.POSITION, ParamTag.COLLECTION}) List<Vec3d> extraSurfaces) {
        this.terrain = terrain;
        grid = new SurfaceGrid(terrain, goals, extraSurfaces);
        traversal = new Traversal(terrain);
        limit = terrain.getBounds().getMaxExpanded();
        var origin = terrain.getSampling().getStart();
        start = grid.find(origin);
        invalidStart = start < 0 ? grid.rejection(origin) : null;
        targets = new int[goals.size()];
        invalidGoals = new Obstruction[goals.size()];
        for (int i = 0; i < targets.length; i++) {
            var point = goals.get(i);
            targets[i] = grid.find(point);
            if (targets[i] < 0) invalidGoals[i] = grid.rejection(point);
        }
        int n = grid.size();
        order = new int[n];
        cost = new double[n];
        parent = new int[n];
        movement = new Movement[n];
        settled = new boolean[n];
        Arrays.fill(cost, Double.POSITIVE_INFINITY);
        Arrays.fill(parent, -1);
        if (start >= 0) cost[start] = 0;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static Search aStar(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target) {
        return walking(terrain, target, null);
    }

    /** A zero-material route needs one label per surface. A missing goal leaves the frontier open. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static Search walking(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target,
            Function<SurfaceGrid, GapJumps> jumps) {
        var search = new Search(terrain, target == null ? List.of() : List.of(target));
        search.tickCosts = jumps != null;
        if (jumps != null) search.jumps = jumps.apply(search.grid);
        search.weighted(target, null);
        return search;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static Search dijkstra(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) List<Vec3d> targets) {
        var search = new Search(terrain, targets);
        search.weighted(null, null);
        return search;
    }

    /** Dijkstra over one constrained frontier. The first settled landing minimizes total route cost. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static Search firstLanding(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam(ParamTag.COST) double maxCost,
            @InfoParam(ParamTag.POSITION) Predicate<Vec3d> within,
            @InfoParam(ParamTag.POSITION) Predicate<Vec3d> eligible) {
        return firstLanding(terrain, maxCost, within, eligible, null, List.of());
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static Search firstLanding(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam(ParamTag.COST) double maxCost,
            @InfoParam(ParamTag.POSITION) Predicate<Vec3d> within,
            @InfoParam(ParamTag.POSITION) Predicate<Vec3d> eligible,
            Function<SurfaceGrid, GapJumps> jumps) {
        return firstLanding(terrain, maxCost, within, eligible, jumps, List.of());
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static Search firstLanding(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam(ParamTag.COST) double maxCost,
            @InfoParam(ParamTag.POSITION) Predicate<Vec3d> within,
            @InfoParam(ParamTag.POSITION) Predicate<Vec3d> eligible,
            Function<SurfaceGrid, GapJumps> jumps,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) List<Vec3d> surfaceSeeds) {
        var seeds = surfaceSeeds == null ? List.<Vec3d>of() : surfaceSeeds;
        var search = new Search(terrain, List.of(), seeds);
        if (!seeds.isEmpty()) search.preferLanding = seeds.get(0);
        search.within = within;
        search.maxCost = maxCost;
        if (jumps != null) search.jumps = jumps.apply(search.grid);
        search.weighted(null, eligible);
        return search;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void weighted(@InfoParam(ParamTag.POSITION) Vec3d heuristicGoal,
            @InfoParam(ParamTag.POSITION) Predicate<Vec3d> eligible) {
        if (start < 0) return;
        if (within != null && !within.test(grid.feet(start))) return;
        var pending = new boolean[grid.size()];
        int remaining = 0;
        for (int goal : targets) {
            if (goal >= 0 && !pending[goal]) {
                pending[goal] = true;
                remaining++;
            }
        }
        if (targets.length > 0 && remaining == 0) return;
        var open = new OpenSet(grid.size());
        open.lower(start, 0);
        IntConsumer update = next -> {
            double lowerBound = heuristicGoal == null ? 0 : tickCosts
                    ? TravelCost.remaining(grid.feet(next), heuristicGoal) : TravelCost.estimate(grid.feet(next), heuristicGoal);
            open.lower(next, cost[next] + lowerBound);
        };
        while (!open.isEmpty() && canExpand()) {
            int node = open.take();
            settled[node] = true;
            order[expanded++] = node;
            repairParent(node);
            if (pending[node] && --remaining == 0) break;
            if (eligible != null && eligible.test(grid.feet(node))) {
                if (preferLanding == null) {
                    selected = node;
                    break;
                }
                var feet = grid.feet(node);
                if (selected < 0 || feet.distanceTo(preferLanding) < grid.feet(selected).distanceTo(preferLanding)) {
                    selected = node;
                }
            }
            visit(node, update, false);
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static Search breadthFirst(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain) {
        var search = new Search(terrain, List.of());
        if (search.start >= 0) search.flood();
        return search;
    }

    /** FIFO discovery order doubles as the final visitation order. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void flood() {
        order[discovered++] = start;
        IntConsumer enqueue = next -> order[discovered++] = next;
        while (expanded < discovered && canExpand()) {
            int node = order[expanded++];
            settled[node] = true;
            visit(node, enqueue, true);
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private boolean canExpand() {
        NavigationException.checkInterrupted();
        exhausted = expanded >= limit;
        return !exhausted;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void visit(int node, IntConsumer improved, @InfoParam(ParamTag.COST) boolean unitCost) {
        // Extra off-centre destinations must not become shortcuts for other goals.
        if (node != start && !grid.isCentre(node)) return;
        var from = grid.feet(node);
        int parentNode = parent[node];
        Predicate<Vec3d> frontier = within == null ? null : to -> within.test(to)
                && cost[node] + Math.hypot(to.x() - from.x(), to.z() - from.z()) <= maxCost;
        grid.neighbours(node, next -> {
            if (settled[next] || (unitCost && Double.isFinite(cost[next]))) return;
            var to = grid.feet(next);
            if (within != null && (!within.test(to) || cost[node] + TravelCost.estimate(from, to) > maxCost)) {
                return;
            }
            Movement mode = traversal.between(from, to);
            if (mode == null) {
                // An edge to an off-centre goal cannot lead anywhere beyond that goal.
                if (traversal.lastObstruction() == Obstruction.UNKNOWN) {
                    if (grid.isCentre(next)) unknownFrontierEdge = true;
                    else unknownApproaches.set(next);
                }
                return;
            }
            if (!unitCost && parentNode >= 0 && mode == WALK && walkLink(parentNode, next)) {
                offer(parentNode, next, WALK, pathEdge(parentNode, next, WALK, false), improved);
            }
            offer(node, next, mode, pathEdge(node, next, mode, unitCost), improved);
        }, frontier);
        if (jumps != null) jumps.visit(node, next -> {
            var to = grid.feet(next);
            if (!settled[next] && (within == null || within.test(to))) {
                double ticks = jumps.routeCost(from, to, Movement.PARKOUR);
                // Landing selections budget all edges in ordinary walking units.
                offer(node, next, Movement.PARKOUR, tickCosts ? ticks : ticks / TravelCost.horizontal(1, false), improved);
            }
        });
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void repairParent(int node) {
        int p = parent[node];
        if (p >= 0 && walkLink(p, node)) {
            cost[node] = cost[p] + pathEdge(p, node, WALK, false);
            movement[node] = WALK;
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private boolean walkLink(@InfoParam(ParamTag.ORIGIN) int from, @InfoParam(ParamTag.DESTINATION) int to) {
        if (from < 0 || to < 0 || from == to) return false;
        var a = grid.feet(from);
        var b = grid.feet(to);
        if (Math.abs(a.y() - b.y()) > EPSILON) return false;
        return traversal.between(a, b) == WALK;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private double pathEdge(@InfoParam(ParamTag.ORIGIN) int from, @InfoParam(ParamTag.DESTINATION) int to,
            @InfoParam(ParamTag.CATEGORY) Movement mode, @InfoParam(ParamTag.COST) boolean unitCost) {
        var a = grid.feet(from);
        var b = grid.feet(to);
        if (unitCost) return 1;
        if (tickCosts) return jumps.routeCost(a, b, mode);
        return TravelCost.edge(a, b, mode);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void offer(@InfoParam(ParamTag.ORIGIN) int node, @InfoParam(ParamTag.DESTINATION) int next,
            @InfoParam(ParamTag.CATEGORY) Movement mode, @InfoParam(ParamTag.COST) double edge, IntConsumer improved) {
        double candidate = cost[node] + edge;
        if (candidate >= cost[next] || candidate > maxCost) return;
        cost[next] = candidate;
        parent[next] = node;
        movement[next] = mode;
        improved.accept(next);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public Set<Obstruction> frontierBlocked() {
        return Set.copyOf(frontierObstructions());
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private EnumSet<Obstruction> frontierObstructions() {
        var reasons = EnumSet.noneOf(Obstruction.class);
        reasons.addAll(grid.blocked());
        reasons.addAll(traversal.blocked());
        if (jumps != null) reasons.addAll(jumps.blocked());
        return reasons;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public Set<Obstruction> blocked() {
        var reasons = frontierObstructions();
        if (invalidStart != null) reasons.add(invalidStart);
        for (var reason : invalidGoals) if (reason != null) reasons.add(reason);
        return Set.copyOf(reasons);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public SearchStatus status() {
        if (selected >= 0) return REACHED;
        if (targets.length == 0) return frontierStatus(COMPLETE);
        SearchStatus aggregate = REACHED;
        for (int i = 0; i < targets.length; i++) {
            SearchStatus result = targetStatus(i);
            if (result == BUDGET_EXHAUSTED) return result;
            if (result == INSUFFICIENT_DATA || aggregate == REACHED) aggregate = result;
        }
        return aggregate;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public SearchStatus targetStatus(int index) {
        if (reached(targets[index])) return REACHED;
        if (invalidGoals[index] != null) return rejected(invalidGoals[index]);
        return frontierStatus(unknownApproaches.get(targets[index]) ? INSUFFICIENT_DATA : UNREACHABLE);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private SearchStatus frontierStatus(@InfoParam(ParamTag.STATUS) SearchStatus known) {
        if (invalidStart != null) return rejected(invalidStart);
        if (exhausted) return BUDGET_EXHAUSTED;
        return unknownFrontierEdge || grid.blocked().contains(Obstruction.UNKNOWN)
                || jumps != null && jumps.blocked().contains(Obstruction.UNKNOWN)
                ? INSUFFICIENT_DATA : known;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OUTCOME})
    private static SearchStatus rejected(@InfoParam(ParamTag.REASON) Obstruction reason) {
        return reason == Obstruction.UNKNOWN || reason == Obstruction.OUT_OF_RANGE
                ? INSUFFICIENT_DATA : UNREACHABLE;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public boolean reached(int node) { return node >= 0 && settled[node]; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Obstruction startObstruction() { return invalidStart; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public Obstruction goalObstruction(int index) { return invalidGoals[index]; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public int target(int index) { return targets[index]; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public int selected() { return selected; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public int expanded() { return expanded; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public int at(int index) { return order[index]; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public Vec3d feet(int node) { return grid.feet(node); }
    /** Continue a completed frontier on the same detached surfaces and node ids. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public SurfaceGrid surfaces() { return grid; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public double cost(int node) { return cost[node]; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public int parent(int node) { return parent[node]; }
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public Movement movement(int node) { return movement[node]; }
}
