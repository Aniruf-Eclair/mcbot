package mcbot.aniruf.navigation.route;

import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.route.constant.RouteGeometryLimits.CORNER_MARGIN;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;

import java.util.ArrayList;
import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.Traversal;
import mcbot.aniruf.navigation.traversal.enums.Movement;

/** Greedy merge of walk-like runs, convex corner insets, and hard anchors. */
final class RoutePathSimplify {
    private RoutePathSimplify() {}

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    static List<RouteStep> simplify(
            @InfoParam(ParamTag.TRAJECTORY) List<RouteStep> steps,
            @InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain) {
        if (steps.isEmpty()) return List.of();
        var traversal = new Traversal(terrain);
        var merged = mergeRuns(steps, traversal);
        double halfX = (terrain.getBody().maxX() - terrain.getBody().minX()) / 2;
        double halfZ = (terrain.getBody().maxZ() - terrain.getBody().minZ()) / 2;
        double cornerInset = Math.max(halfX, halfZ) + CORNER_MARGIN;
        return insetCorners(merged, new Clearance(terrain), cornerInset, traversal);
    }

    private static List<RouteStep> mergeRuns(List<RouteStep> steps, Traversal traversal) {
        var result = new ArrayList<RouteStep>();
        boolean built = false;
        int i = 0;
        while (i < steps.size()) {
            RouteStep first = steps.get(i++);
            int lastMerged = -1;
            built |= isHardAnchor(first.getMovement());
            if (first.getMovement() == WALK) {
                while (i < steps.size() && steps.get(i).getMovement() == WALK) {
                    NavigationException.checkInterrupted();
                    RouteStep next = steps.get(i);
                    if (isHardAnchor(next.getMovement())) break;
                    if (!straight(first, next)) break;
                    if (traversal.between(first.getFrom(), next.getTo()) != WALK) break;
                    lastMerged = i;
                    i++;
                }
            } else if (first.getMovement() == STEP_UP || first.getMovement() == STEP_DOWN) {
                while (i < steps.size() && steps.get(i).getMovement() == first.getMovement()) {
                    NavigationException.checkInterrupted();
                    RouteStep next = steps.get(i);
                    if (built && !straight(first, next)) break;
                    Movement probe = traversal.between(first.getFrom(), next.getTo());
                    if (probe == null || probe != first.getMovement()) break;
                    lastMerged = i;
                    i++;
                }
            }
            if (lastMerged < 0) {
                result.add(first);
            } else {
                var end = steps.get(lastMerged).getTo();
                Movement mode = traversal.between(first.getFrom(), end);
                if (mode == null) {
                    result.add(first);
                } else {
                    result.add(new RouteStep(first.getFrom(), end, mode));
                }
            }
        }
        return List.copyOf(result);
    }

    private static List<RouteStep> insetCorners(
            List<RouteStep> steps, Clearance clearance, double inset, Traversal traversal) {
        if (steps.size() < 2) return steps;
        var points = new ArrayList<Vec3d>(steps.size() + 1);
        points.add(steps.get(0).getFrom());
        for (var step : steps) points.add(step.getTo());
        var baseline = List.copyOf(points);
        for (int v = 1; v < points.size() - 1; v++) {
            if (steps.get(v - 1).getMovement() != WALK || steps.get(v).getMovement() != WALK) {
                continue;
            }
            var prev = points.get(v - 1);
            var vertex = points.get(v);
            var next = points.get(v + 1);
            var adjusted = insetConvexCorner(prev, vertex, next, inset, clearance);
            if (!adjusted.equals(vertex)) points.set(v, adjusted);
        }
        for (int v = 1; v < points.size() - 1; v++) {
            if (!points.get(v).equals(baseline.get(v))
                    && (clearance.walk(points.get(v - 1), points.get(v)) != null
                            || clearance.walk(points.get(v), points.get(v + 1)) != null
                            || clearance.stand(points.get(v)) != null)) {
                points.set(v, baseline.get(v));
            }
        }
        var result = new ArrayList<RouteStep>(steps.size());
        for (int i = 0; i < steps.size(); i++) {
            var from = points.get(i);
            var to = points.get(i + 1);
            Movement mode = steps.get(i).getMovement();
            if (isWalkLike(mode)) {
                Movement checked = traversal.between(from, to);
                if (checked != null && isWalkLike(checked)) {
                    mode = checked;
                } else {
                    from = steps.get(i).getFrom();
                    to = steps.get(i).getTo();
                    mode = steps.get(i).getMovement();
                }
            }
            result.add(new RouteStep(from, to, mode));
        }
        return List.copyOf(result);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private static Vec3d insetConvexCorner(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d prev,
            @InfoParam(ParamTag.POSITION) Vec3d vertex,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d next,
            @InfoParam(ParamTag.DISTANCE) double inset,
            @InfoParam(ParamTag.CONSTRAINT) Clearance clearance) {
        double ix = vertex.x() - prev.x(), iz = vertex.z() - prev.z();
        double ox = next.x() - vertex.x(), oz = next.z() - vertex.z();
        double ilen = Math.hypot(ix, iz), olen = Math.hypot(ox, oz);
        if (ilen <= EPSILON || olen <= EPSILON) return vertex;
        ix /= ilen;
        iz /= ilen;
        ox /= olen;
        oz /= olen;
        double cross = ix * oz - iz * ox;
        if (Math.abs(cross) <= 1e-4) return vertex;

        double bx = ox - ix;
        double bz = oz - iz;
        double blen = Math.hypot(bx, bz);
        if (blen <= EPSILON) return vertex;
        bx /= blen;
        bz /= blen;
        double nx = vertex.x() + (Math.abs(bx) <= EPSILON ? 0 : Math.copySign(inset, bx));
        double nz = vertex.z() + (Math.abs(bz) <= EPSILON ? 0 : Math.copySign(inset, bz));
        var candidate = new Vec3d(nx, vertex.y(), nz);
        if (candidate.equals(vertex)) return vertex;
        if (clearance.walk(prev, vertex) != null || clearance.walk(vertex, next) != null) return vertex;
        if (!insetLegsClear(prev, vertex, next, candidate, clearance)) return vertex;
        return candidate;
    }

    private static boolean insetLegsClear(Vec3d prev, Vec3d vertex, Vec3d next, Vec3d candidate,
            Clearance clearance) {
        if (clearance.stand(candidate) != null) return false;
        boolean incomingAlongZ = Math.abs(vertex.z() - prev.z()) > Math.abs(vertex.x() - prev.x());
        boolean outgoingAlongX = Math.abs(next.x() - vertex.x()) > Math.abs(next.z() - vertex.z());
        var alongIncoming = incomingAlongZ
                ? new Vec3d(vertex.x(), vertex.y(), candidate.z())
                : new Vec3d(candidate.x(), vertex.y(), vertex.z());
        var alongOutgoing = outgoingAlongX
                ? new Vec3d(candidate.x(), vertex.y(), vertex.z())
                : new Vec3d(vertex.x(), vertex.y(), candidate.z());
        return clearance.walk(prev, alongIncoming) == null
                && clearance.walk(alongIncoming, candidate) == null
                && clearance.walk(candidate, alongOutgoing) == null
                && clearance.walk(alongOutgoing, next) == null;
    }

    private static boolean isHardAnchor(Movement movement) {
        return movement == BRIDGE || movement == PILLAR || movement == JUMP || movement == PARKOUR || movement == DROP;
    }

    private static boolean isWalkLike(Movement movement) {
        return movement == WALK || movement == STEP_UP || movement == STEP_DOWN;
    }

    private static boolean straight(RouteStep first, RouteStep next) {
        var a = first.getTo().subtract(first.getFrom());
        var b = next.getTo().subtract(next.getFrom());
        return a.x() * b.z() == a.z() * b.x() && a.dot(b) > 0;
    }
}