package mcbot.aniruf.navigation.surface;

import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

/**
 * Compact column offsets into the standable feet positions. Real starts and requested
 * landings are kept at their exact positions, even when not at a column centre.
 */
public final class SurfaceGrid {
    @InfoParam(ParamTag.DIRECTION)
    private final int side;
    @InfoParam(ParamTag.POSITION)
    private final int minX;
    @InfoParam(ParamTag.POSITION)
    private final int minZ;
    private final double low;
    private final double high;
    private final int[] offsets;
    @InfoParam(ParamTag.POSITION)
    private final List<Vec3d> feet = new ArrayList<>();
    @InfoParam(ParamTag.COLLECTION)
    private final List<Set<Obstruction>> rejected = new ArrayList<>();
    @InfoParam(ParamTag.OBSTRUCTION)
    private final EnumSet<Obstruction> blocked = EnumSet.noneOf(Obstruction.class);
    private final Clearance clearance;
    @InfoParam(ParamTag.SUBJECT)
    private final Box3d body;

    public SurfaceGrid(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) List<Vec3d> targets) {
        this(terrain, targets, List.of());
    }

    public SurfaceGrid(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) List<Vec3d> targets,
            @InfoParam({ParamTag.POSITION, ParamTag.COLLECTION}) List<Vec3d> extraSurfaces) {
        side = terrain.getSide() - 2;
        minX = terrain.getMin().x() + 1;
        minZ = terrain.getMin().z() + 1;
        Vec3d start = terrain.getSampling().getStart();
        low = start.y() - terrain.getBounds().getVerticalRadius() - EPSILON;
        high = start.y() + terrain.getBounds().getVerticalRadius() + EPSILON;
        offsets = new int[side * side + 1];
        clearance = new Clearance(terrain);
        body = terrain.getBody();
        for (int i = 0; i < side * side; i++) {
            NavigationException.checkInterrupted();
            // Exact positions have their own rejection diagnostics in Search. Only the regular
            // grid surfaces describe the frontier shared by all destinations.
            if (column(start) == i) add(start, i);
            for (Vec3d target : targets) {
                if (column(target) == i) add(target, i);
            }
            for (Vec3d surface : extraSurfaces) {
                if (column(surface) == i) add(surface, i);
            }
            var reasons = EnumSet.noneOf(Obstruction.class);
            centres(terrain, i, reasons);
            if (feet.size() == offsets[i] && reasons.isEmpty()) reasons.add(UNSUPPORTED);
            offsets[i + 1] = feet.size();
            rejected.add(reasons);
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private void centres(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain, int index,
            @InfoParam(ParamTag.REASON) Set<Obstruction> reasons) {
        double x = minX + index % side + 0.5;
        double z = minZ + index / side + 0.5;
        double halfX = (body.maxX() - body.minX()) / 2;
        double halfZ = (body.maxZ() - body.minZ()) / 2;
        int stride = terrain.getSide();
        int centre = (index / side + 1) * stride + index % side + 1;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                var col = terrain.getColumns().get(centre + dz * stride + dx);
                if (dx == 0 && dz == 0 && !col.getUnknown().isEmpty()) reasons.add(UNKNOWN);
                for (Box3d box : col.getSolids()) {
                    if (box.maxY() < low || box.maxY() > high || box.minX() >= x + halfX
                            || box.maxX() <= x - halfX || box.minZ() >= z + halfZ || box.maxZ() <= z - halfZ) {
                        continue;
                    }
                    var reason = add(new Vec3d(x, box.maxY(), z), index);
                    if (reason != null) reasons.add(reason);
                }
            }
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private Obstruction add(@InfoParam(ParamTag.POSITION) Vec3d candidate, int index) {
        if (lookup(candidate, offsets[index], feet.size()) >= 0) return null;
        var reason = clearance.stand(candidate);
        if (reason == null) feet.add(candidate);
        return reason;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private int column(@InfoParam(ParamTag.POSITION) Vec3d p) {
        if (p.x() < minX || p.z() < minZ || p.x() >= minX + side || p.z() >= minZ + side
                || p.y() < low || p.y() > high) return -1;
        return ((int) Math.floor(p.z()) - minZ) * side + (int) Math.floor(p.x()) - minX;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private int lookup(@InfoParam(ParamTag.POSITION) Vec3d p, int begin,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) int end) {
        for (int i = begin; i < end; i++) {
            if (p.equals(feet.get(i))) return i;
        }
        return -1;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public int find(@InfoParam(ParamTag.POSITION) Vec3d position) {
        int c = column(position);
        return c < 0 ? -1 : lookup(position, offsets[c], offsets[c + 1]);
    }

    /** Diagnose the requested position alone, independent of alternative heights in its column. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Obstruction rejection(@InfoParam(ParamTag.POSITION) Vec3d position) {
        return column(position) < 0 ? OUT_OF_RANGE : clearance.stand(position);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public boolean isCentre(@InfoParam(ParamTag.IDENTITY) int id) {
        var p = feet.get(id);
        return Math.abs(p.x() - Math.floor(p.x()) - .5) <= EPSILON
                && Math.abs(p.z() - Math.floor(p.z()) - .5) <= EPSILON;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public void neighbours(@InfoParam(ParamTag.IDENTITY) int id, IntConsumer visit) {
        neighbours(id, visit, null);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public void neighbours(@InfoParam(ParamTag.IDENTITY) int id, IntConsumer visit,
            @InfoParam(ParamTag.POSITION) Predicate<Vec3d> frontier) {
        int c = column(feet.get(id));
        int x = c % side;
        int z = c / side;
        for (int j = Math.max(0, z - 1); j <= Math.min(z + 1, side - 1); j++) {
            for (int i = Math.max(0, x - 1); i <= Math.min(x + 1, side - 1); i++) {
                int next = j * side + i;
                var reasons = rejected.get(next);
                if (!reasons.isEmpty() && (frontier == null
                        || frontier.test(new Vec3d(minX + i + .5, feet.get(id).y(), minZ + j + .5)))) {
                    blocked.addAll(reasons);
                }
                for (int k = offsets[next]; k < offsets[next + 1]; k++) {
                    if (id != k) visit.accept(k);
                }
            }
        }
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public int size() { return feet.size(); }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Vec3d feet(@InfoParam(ParamTag.IDENTITY) int id) { return feet.get(id); }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Set<Obstruction> blocked() { return Set.copyOf(blocked); }
}
