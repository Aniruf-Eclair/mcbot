package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.PURSUIT_LOOKAHEAD_SPRINT;
import static mcbot.aniruf.behavior.move.constant.MoveLimits.PURSUIT_LOOKAHEAD_WALK;
import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;

import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.traversal.enums.Movement;

/** Pure-pursuit helpers along an active route polyline. */
final class MoveRoutePursuit {
    private MoveRoutePursuit() {}

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    static double remainingAlongPath(
            @InfoParam(ParamTag.TRAJECTORY) List<RouteStep> path,
            @InfoParam(ParamTag.CURRENT) int segment,
            @InfoParam(ParamTag.POSITION) Vec3d feet) {
        if (path == null || path.isEmpty() || segment >= path.size()) {
            return 0;
        }
        double total = 0;
        var step = path.get(segment);
        var line = step.getTo().subtract(step.getFrom());
        double along = Math.max(0, feet.subtract(step.getFrom()).dot(line.normalize()));
        total += Math.max(0, line.length() - along);
        for (int i = segment + 1; i < path.size(); i++) {
            var edge = path.get(i);
            total += edge.getFrom().distanceTo(edge.getTo());
        }
        return total;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    static Vec3d carrot(
            @InfoParam(ParamTag.TRAJECTORY) List<RouteStep> path,
            @InfoParam(ParamTag.CURRENT) int segment,
            @InfoParam(ParamTag.POSITION) Vec3d feet,
            @InfoParam(ParamTag.STATUS) boolean sprinting,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d pathEnd,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d ultimateTarget) {
        if (path == null || path.isEmpty()) {
            return pathEnd == null ? feet : pathEnd;
        }
        double lookahead = sprinting ? PURSUIT_LOOKAHEAD_SPRINT : PURSUIT_LOOKAHEAD_WALK;
        int index = Math.min(segment, path.size() - 1);
        Vec3d cursor = projectOnSegment(path.get(index), feet);
        double budget = lookahead;
        for (int i = index; i < path.size() && budget > EPSILON; i++) {
            var step = path.get(i);
            Vec3d from = i == index ? cursor : step.getFrom();
            Vec3d to = step.getTo();
            if (isHardAnchor(step.getMovement())) {
                return to;
            }
            if (ultimateTarget != null && to.equals(ultimateTarget)) {
                return to;
            }
            double leg = from.distanceTo(to);
            if (leg <= budget + EPSILON) {
                budget -= leg;
                cursor = to;
                if (i + 1 < path.size() && !straightAtCorner(path, i)) {
                    return to;
                }
                continue;
            }
            return from.add(to.subtract(from).scale(budget / leg));
        }
        return cursor;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    static Vec3d projectOntoPath(
            @InfoParam(ParamTag.TRAJECTORY) List<RouteStep> path,
            @InfoParam(ParamTag.POSITION) Vec3d feet) {
        if (path == null || path.isEmpty()) {
            return feet;
        }
        double best = Double.POSITIVE_INFINITY;
        Vec3d bestPoint = feet;
        int bestIndex = 0;
        for (int i = 0; i < path.size(); i++) {
            var projected = projectOnSegment(path.get(i), feet);
            double dist = projected.distanceTo(feet);
            if (dist < best) {
                best = dist;
                bestPoint = projected;
                bestIndex = i;
            }
        }
        return bestPoint;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    static int segmentAfterProjection(
            @InfoParam(ParamTag.TRAJECTORY) List<RouteStep> path,
            @InfoParam(ParamTag.POSITION) Vec3d feet) {
        if (path == null || path.isEmpty()) {
            return 0;
        }
        int bestIndex = 0;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < path.size(); i++) {
            var projected = projectOnSegment(path.get(i), feet);
            double dist = projected.distanceTo(feet);
            if (dist < best) {
                best = dist;
                bestIndex = i;
                var step = path.get(i);
                if (projected.distanceTo(step.getTo()) < EPSILON && i + 1 < path.size()) {
                    bestIndex = i + 1;
                }
            }
        }
        return bestIndex;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private static boolean straightAtCorner(@InfoParam(ParamTag.TRAJECTORY) List<RouteStep> path, int index) {
        if (index + 1 >= path.size()) {
            return true;
        }
        var a = path.get(index).getTo().subtract(path.get(index).getFrom()).horizontal();
        var b = path.get(index + 1).getTo().subtract(path.get(index + 1).getFrom()).horizontal();
        if (a.lengthSquared() < EPSILON || b.lengthSquared() < EPSILON) {
            return false;
        }
        return a.normalize().dot(b.normalize()) > 0.92;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private static boolean isHardAnchor(@InfoParam(ParamTag.TRAJECTORY) Movement movement) {
        return movement == BRIDGE || movement == PILLAR || movement == JUMP || movement == PARKOUR || movement == DROP;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private static Vec3d projectOnSegment(
            @InfoParam(ParamTag.TRAJECTORY) RouteStep step,
            @InfoParam(ParamTag.POSITION) Vec3d feet) {
        var from = step.getFrom();
        var to = step.getTo();
        var line = to.subtract(from);
        double length = line.length();
        if (length <= EPSILON) {
            return to;
        }
        var direction = line.scale(1 / length);
        double along = Math.max(0, Math.min(length, feet.subtract(from).dot(direction)));
        return from.add(direction.scale(along));
    }
}