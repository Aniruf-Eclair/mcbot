package mcbot.aniruf.navigation.route;

import static mcbot.aniruf.navigation.constant.NavigationLimits.*;
import static mcbot.aniruf.navigation.route.constant.RouteActionLimits.RUNWAY;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.IntConsumer;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.clearance.GroundSupport;
import mcbot.aniruf.navigation.common.Search;
import mcbot.aniruf.navigation.cost.TravelCost;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.surface.SurfaceGrid;
import mcbot.aniruf.navigation.terrain.domain.TerrainColumn;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.Traversal;
import mcbot.aniruf.navigation.traversal.enums.Movement;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

/**
 * Extend the sampled standing graph with straight crossings and climbs. A temporary support
 * belongs only to its own prefix. Other edges can start and end only on measured surfaces.
 */
final class ActionEdges implements Search.GapJumps {
    private static final int MAX_GAP_SPAN = 7;
    private static final int MAX_RISE = 3;
    private static final int[][] CARDINAL = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    interface Visitor {
        @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
        void offer(int landing, @InfoParam(ParamTag.CATEGORY) Movement finish, int placed);
    }

    @InfoParam(ParamTag.EVIDENCE)
    private final TerrainSnapshot terrain;
    @InfoParam(ParamTag.EVIDENCE)
    private final SurfaceGrid grid;
    private final Traversal traversal;
    @InfoParam(ParamTag.SUBJECT)
    private final Clearance body;
    @InfoParam(ParamTag.OXYGEN)
    private final Clearance air;
    @InfoParam(ParamTag.SUBJECT)
    private final Clearance block;
    @InfoParam(ParamTag.CONSTRAINT)
    private final int maxGap;
    @InfoParam(ParamTag.CONSTRAINT)
    private final RoutePolicy policy;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final EnumSet<Obstruction> blocked = EnumSet.noneOf(Obstruction.class);

    ActionEdges(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam(ParamTag.EVIDENCE) SurfaceGrid grid, @InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy) {
        this.terrain = terrain;
        this.grid = grid;
        this.policy = policy;
        this.maxGap = policy.getMaxGap();
        traversal = new Traversal(terrain);
        body = new Clearance(terrain);
        var shape = terrain.getBody();
        air = new Clearance(terrain, new Box3d(shape.minX(), shape.minY(), shape.minZ(),
                shape.maxX(), shape.maxY() + JUMP_APEX, shape.maxZ()));
        block = new Clearance(terrain, new Box3d(0, 0, 0, 1, 1, 1));
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    @Override public Set<Obstruction> blocked() {
        blocked.addAll(grid.blocked());
        blocked.addAll(traversal.blocked());
        return Set.copyOf(blocked);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    void visit(@InfoParam(ParamTag.IDENTITY) int id, int stock, Visitor visitor) {
        Vec3d from = grid.feet(id);
        grid.neighbours(id, next -> {
            Movement mode = traversal.between(from, grid.feet(next));
            if (mode != null) visitor.offer(next, mode, 0);
        });
        actions(id, stock, visitor);
    }

    /** Ordinary edges and unassisted jumps were already expanded on this grid. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    void construction(@InfoParam(ParamTag.IDENTITY) int id, @InfoParam(ParamTag.QUANTITY) int stock, Visitor visitor) {
        actions(id, stock, (landing, finish, placed) -> {
            if (placed > 0) visitor.offer(landing, finish, placed);
        });
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    @Override public void visit(@InfoParam(ParamTag.IDENTITY) int node, IntConsumer landing) {
        actions(node, 0, (id, mode, placed) -> {
            if (mode == PARKOUR && placed == 0) landing.accept(id);
        });
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    @Override public double routeCost(@InfoParam(ParamTag.ORIGIN) Vec3d from,
            @InfoParam(ParamTag.DESTINATION) Vec3d to, @InfoParam(ParamTag.CATEGORY) Movement movement) {
        return TravelCost.route(from, to, movement, 0, policy);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void actions(@InfoParam(ParamTag.IDENTITY) int id, int stock, Visitor visitor) {
        var from = grid.feet(id);
        if (!grid.isCentre(id) || from.y() != Math.floor(from.y()) || !fullSupport(from)) return;
        for (int[] d : CARDINAL) {
            if (stock > 0) climb(from, d[0], d[1], stock, visitor);
            if (maxGap + stock > 0) cross(from, d[0], d[1], stock, visitor);
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void climb(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from, int dx, int dz, int stock, Visitor visitor) {
        for (int rise = 2; rise <= Math.min(MAX_RISE, stock + 1); rise++) {
            var landing = new Vec3d(from.x() + dx, from.y() + rise, from.z() + dz);
            int id = grid.find(landing);
            if (id < 0 || !fullSupport(landing)) continue;
            for (int count = 1; count <= Math.min(stock, rise); count++) {
                var top = new Vec3d(from.x(), from.y() + count, from.z());
                var apex = new Vec3d(top.x(), top.y() - 1 + JUMP_APEX, top.z());
                if (!canPlace(top) || !clear(body.sweep(from, apex))) return;
                if (count == rise - 1 && traversal.between(top, landing) == JUMP) {
                    visitor.offer(id, JUMP, count);
                } else if (count == rise && clear(body.sweep(top, landing))) {
                    // Two adjacent full faces, the last planned support and the natural landing.
                    visitor.offer(id, WALK, count);
                }
            }
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void cross(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from, int dx, int dz, int stock, Visitor visitor) {
        int limit = Math.min(MAX_GAP_SPAN, stock + maxGap);
        for (int gap = 0; gap <= limit; gap++) {
            Vec3d end = offset(from, dx, dz, gap + 1);
            int id = grid.find(end);
            if (id < 0) {
                if (gap == limit || !canPlace(end)) return;
                continue;
            }
            if (gap == 0 || !fullSupport(end) || !clear(body.sweep(from, end))) return;
            if (stock >= gap) visitor.offer(id, WALK, gap);
            if (maxGap == 0 || !clear(body.walk(end, offset(end, dx, dz, RUNWAY)))) return;
            for (int remaining = 1; remaining <= Math.min(maxGap, gap); remaining++) {
                int count = gap - remaining;
                if (count > stock) continue;
                // The new prefix supplies up to two cells behind the launch. Verify the rest.
                if (count < RUNWAY && !clear(body.walk(offset(from, dx, dz, count - RUNWAY), from))) continue;
                Vec3d launch = offset(from, dx, dz, count);
                if (clear(air.sweep(launch, end))) visitor.offer(id, PARKOUR, count);
            }
            return;
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private static Vec3d offset(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from, int dx, int dz,
            @InfoParam(ParamTag.DISTANCE) int length) {
        return new Vec3d(from.x() + dx * length, from.y(), from.z() + dz * length);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private boolean clear(@InfoParam(ParamTag.REASON) Obstruction reason) {
        if (reason == null) return true;
        blocked.add(reason);
        return false;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private TerrainColumn column(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        int x = (int) Math.floor(feet.x()) - terrain.getMin().x();
        int z = (int) Math.floor(feet.z()) - terrain.getMin().z();
        int side = terrain.getSide();
        if (x < 1 || z < 1 || x >= side - 1 || z >= side - 1) return null;
        return terrain.getColumns().get(z * side + x);
    }

    /** Construction needs an actual full block face, not just a tiny contact with a neighbour. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private boolean fullSupport(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        var column = column(feet);
        return column != null && GroundSupport.fullBlock(column.getSolids(), feet);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private boolean canPlace(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        var column = column(feet);
        if (column == null) return false;
        var base = new Vec3d(feet.x(), feet.y() - 1, feet.z());
        int bit = (int) base.y() - terrain.getMin().y();
        return clear(block.sweep(base, base)) && column.getAirMask() != null && bit >= 0 && bit < Long.SIZE
                && (column.getAirMask() & (1L << bit)) != 0;
    }
}
