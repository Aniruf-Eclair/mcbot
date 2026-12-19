package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.WALK_SWEEP_INCREMENT;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.BLOCK_CLEARANCE;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.ENTITY_CLEARANCE;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.HAZARD;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.NO_SUPPORT;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.UNKNOWN_TERRAIN;
import static mcbot.aniruf.navigation.clearance.ClearanceHazards.isHazard;
import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.constant.NavigationLimits.JUMP_APEX;
import static mcbot.aniruf.navigation.traversal.enums.Movement.BRIDGE;
import static mcbot.aniruf.navigation.traversal.enums.Movement.PARKOUR;
import static mcbot.aniruf.navigation.traversal.enums.Movement.PILLAR;
import static mcbot.aniruf.navigation.traversal.enums.Movement.WALK;
import static mcbot.platform.api.world.terrain.enums.TerrainStatus.LOADED;

import java.util.HashMap;
import java.util.Map;
import mcbot.aniruf.behavior.move.enums.MoveStopReason;
import mcbot.aniruf.navigation.clearance.GroundSupport;
import mcbot.aniruf.navigation.clearance.LiveClearance;
import mcbot.aniruf.navigation.constant.ClearanceSamplingLimits;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.posture.PostureBody;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;

/** Live clearance and geometry for route execution using shared navigation rules. */
final class MoveLiveScene {
    private final MoveResources resources;
    private final LiveClearance clearance;
    @InfoParam(ParamTag.RANGE)
    private final double halfWidth;
    @InfoParam(ParamTag.DISTANCE)
    private final double height;
    @InfoParam(ParamTag.AREA)
    final Box3d bodyBox;
    @InfoParam(ParamTag.POSITION)
    final Vec3d feet;
    @InfoParam(ParamTag.POSITION)
    final Vec3d eye;
    @InfoParam(ParamTag.REFERENCE)
    private final Map<BlockRef, BlockSnapshot> checkedBlocks = new HashMap<>();
    @InfoParam(ParamTag.TRAJECTORY)
    Vec3d coastEnd;
    @InfoParam(ParamTag.TRAJECTORY)
    Vec3d inputEnd;
    @InfoParam(ParamTag.TRAJECTORY)
    Vec3d predictedEnd;
    @InfoParam({ParamTag.OBSTRUCTION, ParamTag.POSITION})
    Vec3d supportGap;
    @InfoParam({ParamTag.FAILURE, ParamTag.DESTINATION})
    Vec3d failedEnd;

    MoveLiveScene(MoveResources resources) {
        this.resources = resources;
        var geometry = PostureBody.geometry(resources.access.getDetails(), resources.self.entity());
        bodyBox = geometry.getBodyBox();
        feet = geometry.getFeet();
        eye = geometry.getEye();
        halfWidth = geometry.getHalfWidth();
        height = geometry.getStandingHeight();
        clearance = new LiveClearance(resources.self, resources.access.getBlocks(), resources.access.getCollisions(),
                halfWidth, height);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    static Vec3d feet(@InfoParam(ParamTag.AREA) Box3d box) {
        return PostureBody.feet(box);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    double standingHeight() {
        return height;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    int boundedRadius(@InfoParam(ParamTag.RANGE) int requested) {
        return ClearanceSamplingLimits.boundedRadius(requested, feet.y(), height);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    BlockRef below(@InfoParam(ParamTag.POSITION) Vec3d point) {
        return cell(point.x(), point.y() - 1, point.z());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private BlockRef cell(double x, double y, double z) {
        return new BlockRef(resources.self.dimensionKey(), new Coords((int) Math.floor(x), (int) Math.floor(y),
                (int) Math.floor(z)));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    String solid(@InfoParam(ParamTag.REFERENCE) BlockRef ref) {
        BlockSnapshot state = resources.access.getBlocks().read(ref);
        return state.status() == LOADED && Boolean.FALSE.equals(state.air()) && state.typeKey() != null
                && !isHazard(state.typeKey()) ? state.typeKey() : null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean air(@InfoParam(ParamTag.REFERENCE) BlockRef ref) {
        BlockSnapshot state = resources.access.getBlocks().read(ref);
        return state.status() == LOADED && Boolean.TRUE.equals(state.air());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean stand(@InfoParam(ParamTag.POSITION) Vec3d point) {
        return standReason(point) == null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    MoveStopReason standReason(@InfoParam(ParamTag.POSITION) Vec3d point) {
        return check(point, height, true, false);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    MoveStopReason walkReason(@InfoParam(ParamTag.POSITION) Vec3d point) {
        return check(point, height, true, true);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    MoveStopReason barrier(@InfoParam({ParamTag.TARGET, ParamTag.AREA}) Box3d player) {
        var other = feet(player);
        double bottom = Math.max(feet.y(), other.y());
        double top = Math.min(bodyBox.maxY(), player.maxY());
        if (!(top > bottom)) {
            return UNKNOWN_TERRAIN;
        }
        return barrier(feet, other, bottom, top);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private MoveStopReason barrier(Vec3d from, Vec3d to, double bottom, double top) {
        double dx = Math.abs(to.x() - from.x());
        double dz = Math.abs(to.z() - from.z());
        var between = new Box3d(Math.min(from.x(), to.x()), bottom, Math.min(from.z(), to.z()),
                Math.max(from.x(), to.x()), top, Math.max(from.z(), to.z()))
                .inflate(dx == 0 ? EPSILON : 0, 0, dz == 0 ? EPSILON : 0);
        var result = contacts(between);
        if (result == null || result.getStatus() != LOADED || result.getBlockCollision() == null) {
            return UNKNOWN_TERRAIN;
        }
        if (!result.getBlockCollision()) {
            return null;
        }
        if (Math.min(dx, dz) <= WALK_SWEEP_INCREMENT) {
            return BLOCK_CLEARANCE;
        }
        var middle = from.add(to).scale(.5);
        var first = barrier(from, middle, bottom, top);
        return first != null ? first : barrier(middle, to, bottom, top);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean clear(@InfoParam(ParamTag.POSITION) Vec3d point) {
        return check(point, height, false, false) == null;
    }

    /** Execution-time sweep: body AABB over coast and thrust with centre support on the prediction strip only. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TERRAIN, MethodTag.PREDICTION})
    MoveStopReason groundSweep(@InfoParam(ParamTag.DELTA) Vec3d coast, @InfoParam(ParamTag.DELTA) Vec3d advance) {
        coastEnd = feet.add(coast);
        inputEnd = feet.add(advance);
        predictedEnd = coastEnd.add(advance);
        failedEnd = supportGap = null;
        double minX = Math.min(0, coast.x()) + Math.min(0, advance.x());
        double minZ = Math.min(0, coast.z()) + Math.min(0, advance.z());
        double maxX = Math.max(0, coast.x()) + Math.max(0, advance.x());
        double maxZ = Math.max(0, coast.z()) + Math.max(0, advance.z());
        var box = new Box3d(bodyBox.minX() + minX, feet.y(), bodyBox.minZ() + minZ,
                bodyBox.maxX() + maxX, Math.max(bodyBox.maxY(), feet.y() + height), bodyBox.maxZ() + maxZ);
        var result = contacts(box);
        var reason = contactReason(result, true);
        if (reason == NO_SUPPORT) {
            supportGap = feet;
        }
        if (reason != null) {
            return reason;
        }
        if (unsupported(result, predictedEnd)) {
            return NO_SUPPORT;
        }
        if (coast.lengthSquared() > 0 && advance.lengthSquared() > 0
                && (unsupported(result, coastEnd) || unsupported(result, inputEnd))) {
            return NO_SUPPORT;
        }
        return blocksReason(box);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    MoveStopReason sweep(@InfoParam({ParamTag.DELTA, ParamTag.POSITION}) Vec3d offset) {
        int samples = Math.max(1, (int) Math.ceil(offset.length() / WALK_SWEEP_INCREMENT));
        for (int i = 1; i <= samples; i++) {
            var reason = walkReason(feet.add(offset.scale((double) i / samples)));
            if (reason != null) {
                return reason;
            }
        }
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean launch(@InfoParam(ParamTag.TRAJECTORY) RouteStep step) {
        var from = step.getFrom();
        var to = step.getTo();
        if (step.getMovement() == PARKOUR) {
            var direction = to.subtract(from).normalize();
            return clearance.launchHeadroom(from)
                    && clearance.runway(from, direction.scale(-1))
                    && clearance.runway(to, direction);
        }
        if (check(from, height + JUMP_APEX, true, false) != null) {
            return false;
        }
        return switch (step.getMovement()) {
            case PILLAR -> true;
            case JUMP -> check(to, height + JUMP_APEX - (to.y() - from.y()), true, false) == null;
            default -> false;
        };
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    boolean runway(@InfoParam(ParamTag.POSITION) Vec3d bank, @InfoParam(ParamTag.DIRECTION) Vec3d direction) {
        return clearance.runway(bank, direction);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    MoveStopReason approach(@InfoParam(ParamTag.TRAJECTORY) RouteStep step) {
        if (step.getMovement() == BRIDGE || step.getMovement() == PILLAR) {
            return null;
        }
        var to = step.getTo();
        var delta = to.subtract(feet).horizontal();
        if (step.getMovement() == WALK && delta.length() > mcbot.aniruf.behavior.move.constant.MoveLimits.BRAKE_DISTANCE) {
            return standReason(feet.add(delta.normalize().scale(mcbot.aniruf.behavior.move.constant.MoveLimits.BRAKE_DISTANCE)));
        }
        return standReason(to);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private MoveStopReason check(@InfoParam(ParamTag.POSITION) Vec3d point, @InfoParam(ParamTag.DISTANCE) double clearanceHeight,
            @InfoParam(ParamTag.CONSTRAINT) boolean support, @InfoParam(ParamTag.CONSTRAINT) boolean centerSupport) {
        double x = point.x(), y = point.y(), z = point.z();
        var box = new Box3d(x - halfWidth, y, z - halfWidth, x + halfWidth, y + clearanceHeight, z + halfWidth);
        var result = contacts(box);
        var reason = contactReason(result, support);
        if (reason != null) {
            return reason;
        }
        if (centerSupport && !GroundSupport.covers(result.getSupports(), point, point)) {
            return NO_SUPPORT;
        }
        return blocksReason(box);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TERRAIN, MethodTag.PREDICTION})
    private boolean unsupported(@InfoParam(ParamTag.EVIDENCE) CollisionQueryResult contacts,
            @InfoParam(ParamTag.DESTINATION) Vec3d end) {
        supportGap = GroundSupport.firstGap(contacts.getSupports(), feet, end);
        if (supportGap == null) {
            return false;
        }
        failedEnd = end;
        return true;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private CollisionQueryResult contacts(@InfoParam(ParamTag.AREA) Box3d box) {
        var param = new CollisionQueryParam(resources.self.dimensionKey(), box);
        param.setActor(resources.self.entity());
        return resources.access.getCollisions().query(param);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static MoveStopReason contactReason(@InfoParam(ParamTag.RESULT) CollisionQueryResult result,
            @InfoParam(ParamTag.CONSTRAINT) boolean support) {
        if (result == null || result.getStatus() != LOADED || result.getBlockCollision() == null
                || result.getEntityCollision() == null) {
            return UNKNOWN_TERRAIN;
        }
        if (result.getBlockCollision()) {
            return BLOCK_CLEARANCE;
        }
        if (result.getEntityCollision()) {
            return ENTITY_CLEARANCE;
        }
        var supports = result.getSupports();
        if (support && supports == null) {
            return UNKNOWN_TERRAIN;
        }
        if (support && supports.isEmpty()) {
            return NO_SUPPORT;
        }
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private MoveStopReason blocksReason(@InfoParam(ParamTag.AREA) Box3d box) {
        for (int columnX = (int) Math.floor(box.minX()); columnX < box.maxX(); columnX++) {
            for (int columnZ = (int) Math.floor(box.minZ()); columnZ < box.maxZ(); columnZ++) {
                for (int row = (int) Math.floor(Math.nextDown(box.minY())); row < box.maxY(); row++) {
                    var block = checkedBlocks.computeIfAbsent(cell(columnX, row, columnZ),
                            resources.access.getBlocks()::read);
                    if (block == null || block.status() != LOADED || block.typeKey() == null) {
                        return UNKNOWN_TERRAIN;
                    }
                    if (isHazard(block.typeKey())) {
                        return HAZARD;
                    }
                }
            }
        }
        return null;
    }
}