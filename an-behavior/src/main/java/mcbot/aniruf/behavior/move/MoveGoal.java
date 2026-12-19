package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.ARRIVAL_RADIUS;
import static mcbot.aniruf.behavior.move.constant.MoveLimits.MIN_ENTITY_CLEARANCE;
import static mcbot.aniruf.behavior.move.constant.MoveLimits.REFERENCE_TRAVEL_RADIUS;
import static mcbot.aniruf.navigation.constant.ClearanceSamplingLimits.MAX_ELEVATION;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.APPROACHED;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.OUT_OF_RANGE;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.REFERENCE_INVALID;
import static mcbot.aniruf.behavior.move.enums.MoveStage.GOAL;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.*;
import static mcbot.aniruf.perception.scene.enums.SceneReferenceLiveStatus.VALID;

import java.util.function.LongSupplier;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.navigation.route.RouteLanding;
import mcbot.aniruf.navigation.route.domain.RouteLandingParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.domain.RouteAnchor;
import mcbot.aniruf.perception.scene.SceneReferenceLiveCheck;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.perception.scene.enums.SceneReferenceLiveStatus;
import mcbot.aniruf.perception.scene.enums.SceneReferenceStatus;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
/** The request's fixed selection constraints and its server-thread reference checks. */
public final class MoveGoal {
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final Vec3d origin;
    @InfoParam(ParamTag.DIRECTION)
    private final Vec3d direction;
    @InfoParam(ParamTag.RANGE)
    private final double radius;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    private final String referenceId;
    private final MoveResources resources;
    private final EntityRead entities;
    private final SceneReferenceResolver references;
    private final SceneReferenceLiveCheck liveCheck;
    private final LongSupplier serverTick;
    @InfoParam(ParamTag.TARGET)
    private RouteAnchor anchor;

    public MoveGoal(Vec3d origin, Vec3d direction, double radius, String referenceId, MoveResources resources,
            EntityRead entities, SceneReferenceResolver references, SceneReferenceLiveCheck liveCheck,
            LongSupplier serverTick) {
        this.origin = origin;
        this.direction = direction;
        this.radius = radius;
        this.referenceId = referenceId;
        this.resources = resources;
        this.entities = entities;
        this.references = references;
        this.liveCheck = liveCheck;
        this.serverTick = serverTick;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    Vec3d origin() {
        return origin;
    }

    Vec3d exploreDirection() {
        return direction;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    double landingRadius() {
        return radius;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    RouteAnchor anchor() {
        return anchor;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    double travelRadius() {
        return referenceId != null ? REFERENCE_TRAVEL_RADIUS : radius;
    }

    boolean hasReference() {
        return referenceId != null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    MoveOutcome resolve(@InfoParam(ParamTag.POSITION) Vec3d frozenOrigin,
            @InfoParam(ParamTag.EVIDENCE) MoveFacts facts) {
        if (referenceId == null) return null;
        var param = new SceneReferenceParam(referenceId, resources.self, serverTick.getAsLong());
        var observed = liveCheck.check(param);
        if (observed.getStatus() != VALID) {
            var stored = references.resolve(param);
            if (stored.getStatus() != SceneReferenceStatus.RESOLVED) {
                return reject(facts, observed.getStatus() != SceneReferenceLiveStatus.VALID
                        ? observed.getStatus() : stored.getStatus());
            }
            Vec3d point;
            double minDistance = 0;
            if (stored.getEntity() != null) {
                var ref = stored.getEntity();
                if (!resources.self.dimensionKey().equals(ref.dimensionKey()) || ref.equals(resources.self.entity())) {
                    return reject(facts, REFERENCE_CHANGED);
                }
                EntitySnapshot entity;
                try {
                    entity = entities.read(ref);
                } catch (RuntimeException unavailable) {
                    return reject(facts, REFERENCE_CHANGED);
                }
                if (entity == null || !entity.alive() || !ref.equals(entity.ref())
                        || !ref.uuid().equals(entity.identity().uuid())) return reject(facts, REFERENCE_CHANGED);
                var position = entity.placement().position();
                point = new Vec3d(position.x(), position.y(), position.z());
                minDistance = MIN_ENTITY_CLEARANCE;
            } else {
                var ref = stored.getBlock();
                var position = stored.getWorldPoint();
                if (ref == null || position == null || !resources.self.dimensionKey().equals(ref.dimensionKey())) {
                    return reject(facts, REFERENCE_CHANGED);
                }
                BlockSnapshot block;
                try {
                    block = resources.access.getBlocks().read(ref);
                } catch (RuntimeException unavailable) {
                    return reject(facts, UNKNOWN_TERRAIN);
                }
                if (block == null || block.status() != TerrainStatus.LOADED || block.typeKey() == null) {
                    return reject(facts, UNKNOWN_TERRAIN);
                }
                if (!ref.equals(block.ref()) || !Boolean.FALSE.equals(block.air())
                        || !block.typeKey().equals(stored.getBlockTypeKey())) {
                    return reject(facts, REFERENCE_CHANGED);
                }
                point = new Vec3d(position.x(), position.y(), position.z());
            }
            if (!WalkTargets.finite(point)) return reject(facts, UNKNOWN_TERRAIN);
            if (point.subtract(frozenOrigin).horizontal().length() > travelRadius() + radius
                    || Math.abs(point.y() - frozenOrigin.y()) > MAX_ELEVATION + radius) {
                return reject(facts, REFERENCE_OUT_OF_RANGE);
            }
            anchor = new RouteAnchor(point, radius, radius, minDistance);
            return null;
        }

        Vec3d point;
        double minDistance = 0;
        if (observed.getEntity() != null) {
            var ref = observed.getEntity();
            if (!resources.self.dimensionKey().equals(observed.getDimensionKey()) || ref.equals(resources.self.entity())) {
                return reject(facts, REFERENCE_CHANGED);
            }
            var position = observed.getLivePoint();
            if (position == null) return reject(facts, REFERENCE_CHANGED);
            point = new Vec3d(position.x(), position.y(), position.z());
            minDistance = MIN_ENTITY_CLEARANCE;
        } else {
            var position = observed.getLivePoint();
            if (position == null || observed.getBlock() == null) return reject(facts, REFERENCE_CHANGED);
            point = new Vec3d(position.x(), position.y(), position.z());
        }
        if (!WalkTargets.finite(point)) return reject(facts, UNKNOWN_TERRAIN);
        if (point.subtract(frozenOrigin).horizontal().length() > travelRadius() + radius
                || Math.abs(point.y() - frozenOrigin.y()) > MAX_ELEVATION + radius) {
            return reject(facts, REFERENCE_OUT_OF_RANGE);
        }
        anchor = new RouteAnchor(point, radius, radius, minDistance);
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    MoveOutcome verify(@InfoParam(ParamTag.POSITION) Vec3d firstFeet,
            @InfoParam(ParamTag.POSITION) Vec3d point, @InfoParam(ParamTag.EVIDENCE) MoveFacts facts) {
        var fixedOrigin = origin == null ? firstFeet : origin;
        var failure = resolve(fixedOrigin, facts);
        if (failure != null) return failure;
        if (!nearAnchor(point)) return reject(facts, REFERENCE_OUT_OF_RANGE);
        if (accepts(firstFeet, point)) return null;
        facts.stage(GOAL);
        return OUT_OF_RANGE;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean accepts(@InfoParam(ParamTag.POSITION) Vec3d firstFeet, @InfoParam(ParamTag.POSITION) Vec3d point) {
        return RouteLanding.accepts(landing(firstFeet, point));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean contains(@InfoParam(ParamTag.POSITION) Vec3d firstFeet, @InfoParam(ParamTag.POSITION) Vec3d point) {
        return RouteLanding.contains(landing(firstFeet, point));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private boolean nearAnchor(@InfoParam(ParamTag.POSITION) Vec3d point) {
        return RouteLanding.nearAnchor(landing(null, point));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private RouteLandingParam landing(@InfoParam(ParamTag.POSITION) Vec3d firstFeet,
            @InfoParam(ParamTag.POSITION) Vec3d point) {
        return new RouteLandingParam(origin, direction, radius, travelRadius(), referenceId != null, anchor,
                firstFeet, point, ARRIVAL_RADIUS);
    }

    MoveOutcome referenceArrival(Vec3d firstFeet, Vec3d feet) {
        if (referenceId == null) return MoveOutcome.ARRIVED;
        if (accepts(firstFeet, feet)) return MoveOutcome.ARRIVED;
        if (nearAnchor(feet)) return APPROACHED;
        return OUT_OF_RANGE;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static MoveOutcome reject(@InfoParam(ParamTag.EVIDENCE) MoveFacts facts,
            @InfoParam(ParamTag.REASON) Enum<?> reason) {
        facts.stage(GOAL);
        facts.reason(reason);
        return REFERENCE_INVALID;
    }

}