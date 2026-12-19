package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.MoveStage.*;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.*;
import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.constant.NavigationLimits.MAX_DROP;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.enums.MoveStage;
import mcbot.aniruf.behavior.move.enums.MoveStopReason;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.motion.look.GazeProfile;
import mcbot.aniruf.motion.look.LookTurnMotionShaper;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.navigation.route.RouteRequest;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RouteRequestParam;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.posture.PostureBody;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;

/** Route execution. Public moves retain their route and recovery budget across dispatches. */
@RequiredArgsConstructor
public final class MoveRun implements MovementRun {
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d target;
    private final Function<RouteParam, CompletableFuture<RouteResult>> plan;
    private final Function<RouteParam, CompletableFuture<RouteResult>> prefetchPlan;
    private final AnirufActionScheduler actions;
    @InfoParam(ParamTag.OWNER)
    private final long owner;
    private final MoveResources resources;
    private final MoveTrace trace;
    @InfoParam(ParamTag.EVIDENCE)
    private final MoveFacts facts;
    @InfoParam(ParamTag.GOAL)
    private final MoveGoal goal;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean publicRequest;
    private final LookTurnMotionShaper gaze = new LookTurnMotionShaper(GazeProfile.SOCIAL);
    @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
    private Vec3d destination;
    @InfoParam(ParamTag.CONSTRAINT)
    private boolean relay;
    @InfoParam({ParamTag.DISTANCE, ParamTag.PROGRESS})
    private double bestRelayDistance = Double.POSITIVE_INFINITY;
    @InfoParam(ParamTag.RESULT)
    private CompletableFuture<RouteResult> query;
    @InfoParam(ParamTag.RESULT)
    private CompletableFuture<RouteResult> prefetchQuery;
    @InfoParam(ParamTag.CONSTRAINT)
    private RoutePolicy policy;
    @InfoParam(ParamTag.TRAJECTORY)
    private List<RouteStep> path;
    private int segment;
    @InfoParam(ParamTag.CURRENT)
    private MoveSegment current;
    @InfoParam(ParamTag.CONSTRAINT)
    private boolean rolling;
    @InfoParam(ParamTag.QUANTITY)
    private int replans;
    @InfoParam(ParamTag.QUANTITY)
    private int consecutiveReplans;
    @InfoParam({ParamTag.PROGRESS, ParamTag.DISTANCE})
    private double bestTargetDistance = Double.POSITIVE_INFINITY;
    @InfoParam({ParamTag.PREVIOUS, ParamTag.DISTANCE})
    private double bestAtReplan;
    @InfoParam(ParamTag.QUANTITY)
    private int pushesAtReplan;
    @InfoParam(ParamTag.CONSTRAINT)
    private boolean requireWalkEnvelope;
    private int obstacleWaitFrames;
    private MoveStopReason stopping;
    @InfoParam(ParamTag.CONSTRAINT)
    private boolean validateOnResume;
    private boolean replanInterrupted;
    @InfoParam(ParamTag.POSITION)
    private Vec3d previousFeet;
    @InfoParam(ParamTag.STATUS)
    private boolean previouslyGrounded;
    @InfoParam(ParamTag.TIMESTAMP)
    private long previousTick;

    /** Null means the task is still running. Never wait on the navigation worker. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    @Override public MoveOutcome tick(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body) {
        var motion = body.kinematics();
        var position = body.placement().position();
        var terrain = resources.expanded() ? new MoveLiveScene(resources) : null;
        var feet = terrain == null ? new Vec3d(position.x(), position.y(), position.z()) : terrain.feet;
        if (!WalkTargets.matches(resources.self, body) || !WalkTargets.finite(feet)) return INSUFFICIENT_DATA;
        long sampleTick = body.placement().worldGameTime();
        boolean missedSample = publicRequest && previousFeet != null && sampleTick != previousTick + 1;
        previouslyGrounded = motion.onGround();
        var observed = previousFeet == null || missedSample ? null : feet.subtract(previousFeet).horizontal();
        previousFeet = feet;
        previousTick = sampleTick;
        var reported = new Vec3d(motion.velocity().x(), 0, motion.velocity().z());
        var velocity = observed != null && observed.lengthSquared() > reported.lengthSquared() ? observed : reported;
        if (publicRequest && !WalkTargets.finite(velocity)) return INSUFFICIENT_DATA;
        boolean settled = observed != null && velocity.lengthSquared() < MOVE_STOP_SPEED * MOVE_STOP_SPEED;
        var coast = feet.add(velocity.scale(MOVE_COAST_TICKS));
        facts.observe(feet);
        if (goal != null && goal.exploreDirection() != null) facts.noteForward(goal.exploreDirection(), feet);
        if (motion.inWater() || motion.inLava()) {
            facts.reason(HAZARD);
            return UNSUPPORTED_TERRAIN;
        }
        if (!motion.onGround() && (path == null || terrain == null || stopping != null)) {
            facts.reason(NO_SUPPORT);
            return UNSUPPORTED_TERRAIN;
        }
        if (publicRequest && target != null && motion.onGround()) {
            observeRecovery(feet.distanceTo(target), observed != null);
        }
        if (missedSample) {
            if (current != null) current.pause();
            return brake();
        }
        if (replanInterrupted) {
            facts.stage(EXECUTION);
            return INTERRUPTED;
        }
        // A sender is a one-shot stop condition, not a candidate landing or a moving route endpoint.
        // Check before planning, recovering or spending a block, even on the very first dispatch.
        if (resources.player != null) {
            var player = resources.playerBounds();
            if (player == null) return lostPlayer();
            var point = MoveLiveScene.feet(player);
            if (motion.onGround() && nearPlayer(feet, point)) {
                if (!Double.isFinite(motion.velocity().y())) return INSUFFICIENT_DATA;
                if (!resources.validPlayer(sampleTick)) return lostPlayer();
                var reason = terrain.groundSweep(coast.subtract(feet), Vec3d.ZERO);
                if (reason == null) reason = terrain.barrier(player);
                if (reason != null) return blockedGoal(reason);
                facts.stage(EXECUTION);
                return APPROACHED;
            }
        }
        // Braking shrinks the prediction. A clear shorter sweep cannot certify the rejected approach.
        if (stopping == NO_SUPPORT) return recover(body, terrain, settled, stopping);
        if (validateOnResume) {
            if (!motion.onGround()) return UNSUPPORTED_TERRAIN;
            var failure = checkGoal(terrain);
            if (failure != null) return failure;
            var reason = terrain.walkReason(destination);
            if (reason != null) return invalidDestination(body, terrain, settled, reason);
            validateOnResume = false;
            facts.stage(EXECUTION);
        }
        if (path == null) {
            if (target != null && terrain == null && Math.abs(feet.y() - target.y()) > HEIGHT_TOLERANCE) {
                return UNSUPPORTED_TERRAIN;
            }
            if (target != null && atTarget(feet, target)) {
                if (publicRequest) {
                    return verifyArrival(feet, target, terrain);
                }
                return ARRIVED;
            }
            if (query == null) {
                var failure = begin(feet, terrain);
                if (failure != null) return failure;
            }
            RouteResult result;
            try {
                result = query.getNow(null);
            } catch (CompletionException failure) {
                if (!(failure.getCause() instanceof TimeoutException)) throw failure;
                facts.reason(TIMEOUT);
                return BUDGET_EXHAUSTED;
            }
            if (result == null) return null;
            query = null;
            trace.route(result);
            switch (result.getStatus()) {
                case UNREACHABLE -> { return rejected(result, UNREACHABLE); }
                case INSUFFICIENT_DATA -> { return rejected(result, INSUFFICIENT_DATA); }
                case BUDGET_EXHAUSTED -> { return rejected(result, BUDGET_EXHAUSTED); }
                case COMPLETE -> { return rejected(result, FAILED); }
                case REACHED -> path = result.getSimplified();
            }
            destination = publicRequest ? result.getSelectedTarget() : target;
            if (destination == null && !relay) destination = target;
            if (destination == null || path == null) return OFF_ROUTE;
            relay = publicRequest && target != null && !target.equals(destination);
            if (relay && (path.isEmpty() || !WalkTargets.finite(destination)
                    || destination.distanceTo(target) + ARRIVAL_RADIUS >= feet.distanceTo(target))) return OFF_ROUTE;
            if (goal != null) {
                facts.select(destination);
                var failure = goal.verify(facts.first, destination, facts);
                if (failure != null) return failure;
            }
            if (path.isEmpty()) {
                if (!atTarget(feet, destination)) return OFF_ROUTE;
                return verifyArrival(feet, destination, terrain);
            }
            if (!permitted()) return UNSUPPORTED_TERRAIN;
            if (!destination.equals(path.get(path.size() - 1).getTo())) return OFF_ROUTE;
            if (publicRequest) {
                var reason = terrain.walkReason(destination);
                if (reason != null) return invalidDestination(body, terrain, settled, reason);
            }
            facts.stage(EXECUTION);
        }

        var view = body.view().orElse(null);
        if (view == null || !Float.isFinite(view.yaw()) || publicRequest && !Float.isFinite(view.pitch())) {
            return INSUFFICIENT_DATA;
        }
        if (publicRequest && relay && terrain != null) {
            maybePrefetch(feet, terrain);
        }
        while (segment < path.size()) {
            var step = path.get(segment);
            boolean building = publicRequest && (step.getMovement() == BRIDGE || step.getMovement() == PILLAR);
            if (building && goal != null) {
                var failure = checkGoal(terrain);
                if (failure != null) return failure;
            }
            if (current == null) {
                var next = routeNext(path, segment);
                var bank = building ? landing() : null;
                if (building && bank == null) return UNSUPPORTED_TERRAIN;
                current = new MoveSegment(path, segment, step, next, actions, owner, resources, facts, goal, rolling,
                        bank, publicRequest ? gaze : null, relay && publicRequest, target);
            }
            boolean acceptArrival = true;
            if (goal != null && segment == path.size() - 1 && atTarget(feet, destination)) {
                var failure = goal.verify(facts.first, destination, facts);
                if (failure != null) return failure;
                acceptArrival = goal.accepts(facts.first, feet);
            }
            var outcome = current.advance(body, feet, view, terrain, acceptArrival, publicRequest ? velocity : null);
            if (publicRequest && outcome == OFF_ROUTE && current.obstruction() != null && motion.onGround()) {
                return recover(body, terrain, settled, current.obstruction());
            }
            if (stopping != null) {
                stopping = null;
                if (outcome == null) facts.stage(EXECUTION);
            }
            if (outcome == null) {
                return null;
            }
            if (outcome != ARRIVED) {
                if (outcome == PLACEMENT_FAILED) {
                    if (current != null) current.close();
                    current = null;
                }
                if (!publicRequest && (outcome == OFF_ROUTE || outcome == STUCK) && terrain != null && motion.onGround()
                        && replans < MAX_REPLANS) {
                    replans++;
                    trace.replan(outcome, segment, 0);
                    resetRoute();
                    return null;
                }
                return outcome;
            }
            if (publicRequest && destination != null && atTarget(feet, destination) && !relay) {
                current.close();
                current = null;
                segment = path.size();
                break;
            }
            rolling = current.carries();
            current.close();
            current = null;
            segment++;
        }
        if (!publicRequest) return ARRIVED;
        boolean atLeg = atLegDestination(feet, destination);
        if (target != null && atTarget(feet, target)) {
            return verifyArrival(feet, target, terrain);
        }
        if (!atLeg && prefetchQuery == null) {
            return OFF_ROUTE;
        }
        var outcome = atLeg ? verifyArrival(feet, destination, terrain) : ARRIVED;
        if (outcome == ARRIVED && relay && target != null && !atTarget(feet, target) && segment >= path.size()) {
            if (terrain != null) {
                maybePrefetch(feet, terrain);
            }
            if (terrain != null && absorbPrefetch(feet, terrain)) {
                return advanceAfterSplice(body, feet, view, terrain, publicRequest ? velocity : null);
            }
            double remaining = feet.distanceTo(target);
            if (!facts.hasPushed() || remaining + PROGRESS_DISTANCE >= bestRelayDistance) {
                if (prefetchQuery != null) {
                    facts.stage(EXECUTION);
                    return MoveSegment.relaySeamHeading(actions, owner, facts, view, path.get(path.size() - 1));
                }
                facts.reason(NO_PROGRESS);
                return stopped(STUCK);
            }
            bestRelayDistance = remaining;
            facts.reachedRelay();
            resetRoute();
            return null;
        }
        return outcome;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private MoveOutcome advanceAfterSplice(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body,
            @InfoParam(ParamTag.POSITION) Vec3d feet, @InfoParam(ParamTag.ORIENTATION) EntityView view,
            MoveLiveScene terrain, @InfoParam(ParamTag.VELOCITY) Vec3d groundVelocity) {
        if (segment >= path.size()) {
            return null;
        }
        if (current == null) {
            var step = path.get(segment);
            var next = routeNext(path, segment);
            boolean building = publicRequest && (step.getMovement() == BRIDGE || step.getMovement() == PILLAR);
            var bank = building ? landing() : null;
            if (building && bank == null) {
                return UNSUPPORTED_TERRAIN;
            }
            current = new MoveSegment(path, segment, step, next, actions, owner, resources, facts, goal, rolling, bank,
                    publicRequest ? gaze : null, relay && publicRequest, target);
        }
        var advanced = current.advance(body, feet, view, terrain, true, groundVelocity);
        if (advanced == ARRIVED) {
            rolling = current.carries();
            current.close();
            current = null;
            segment++;
        } else if (advanced == PLACEMENT_FAILED) {
            current.close();
            current = null;
        }
        return advanced;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private MoveOutcome brake() {
        return MoveSegment.brake(actions, owner);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PLAYER, MethodTag.ASSESSMENT})
    private static boolean nearPlayer(@InfoParam(ParamTag.POSITION) Vec3d feet,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d player) {
        var offset = feet.subtract(player);
        return offset.horizontalDistanceSquared() <= SENDER_RADIUS * SENDER_RADIUS
                && Math.abs(offset.y()) <= SENDER_HEIGHT;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PLAYER, MethodTag.OUTCOME})
    private MoveOutcome lostPlayer() {
        facts.stage(GOAL);
        facts.reason(REFERENCE_CHANGED);
        return REFERENCE_INVALID;
    }

    /** Only measured grounded progress towards the original request restores retries.
     * Keep the low-water mark across detours, relays, successful searches and pauses. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private void observeRecovery(@InfoParam(ParamTag.DISTANCE) double remaining,
            @InfoParam(ParamTag.CONDITION) boolean consecutiveSample) {
        bestTargetDistance = Math.min(bestTargetDistance, remaining);
        if (consecutiveReplans == 0) return;
        if (!consecutiveSample || facts.pushes() == pushesAtReplan) {
            bestAtReplan = bestTargetDistance;
        } else if (remaining + REPLAN_PROGRESS_DISTANCE <= bestAtReplan) {
            consecutiveReplans = 0;
            obstacleWaitFrames = 0;
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private MoveOutcome recover(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body, MoveLiveScene terrain,
            boolean settled, @InfoParam(ParamTag.OBSTRUCTION) MoveStopReason obstruction) {
        if (stopping == null) {
            trace.blocked(obstruction, segment, path != null && segment < path.size() ? path.get(segment) : null,
                    destination, terrain);
        }
        stopping = obstruction;
        facts.reason(obstruction);
        if (obstruction != NO_SUPPORT) {
            if (obstruction != BLOCK_CLEARANCE && obstruction != ENTITY_CLEARANCE) return blockedGoal(obstruction);
            if (target != null && !relay && body != null
                    && (facts.hadHorizontalContact()
                    || Boolean.TRUE.equals(body.kinematics().horizontalCollision()))) {
                stopping = null;
                obstacleWaitFrames = 0;
                if (Boolean.TRUE.equals(body.kinematics().horizontalCollision())) facts.noteHorizontalContact();
                return blockedGoal(obstruction, true);
            }
        }
        if (consecutiveReplans >= MAX_CONSECUTIVE_REPLANS) return BLOCKED;
        var support = terrain.groundSweep(Vec3d.ZERO, Vec3d.ZERO);
        if (support != null) {
            facts.reason(support);
            return BLOCKED;
        }
        var failure = checkGoal(terrain);
        if (failure != null) return failure;
        if (target != null && !relay) {
            var reason = terrain.walkReason(destination);
            if (reason != null) {
                if (body != null && Boolean.TRUE.equals(body.kinematics().horizontalCollision())) {
                    facts.noteHorizontalContact();
                    return blockedGoal(reason, true);
                }
                return blockedGoal(reason, false);
            }
        }
        replans++;
        consecutiveReplans++;
        bestAtReplan = bestTargetDistance;
        pushesAtReplan = facts.pushes();
        requireWalkEnvelope = obstruction == NO_SUPPORT;
        trace.replan(BLOCKED, segment, consecutiveReplans);
        stopping = null;
        validateOnResume = false;
        resetRoute();
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private MoveOutcome checkGoal(MoveLiveScene terrain) {
        if (goal != null) {
            var failure = goal.verify(facts.first, destination, facts);
            if (failure != null) return failure;
            if (!goal.contains(facts.first, terrain.feet)) {
                facts.reason(LEFT_LINE);
                return OFF_ROUTE;
            }
        }
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private MoveOutcome invalidDestination(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body, MoveLiveScene terrain,
            boolean settled, @InfoParam(ParamTag.OBSTRUCTION) MoveStopReason reason) {
        if (relay && reason == NO_SUPPORT) return recover(body, terrain, settled, reason);
        if (body != null && Boolean.TRUE.equals(body.kinematics().horizontalCollision())
                && (reason == BLOCK_CLEARANCE || reason == ENTITY_CLEARANCE)) {
            facts.noteHorizontalContact();
            return blockedGoal(reason, true);
        }
        return blockedGoal(reason, false);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    private MoveOutcome blockedGoal(@InfoParam(ParamTag.OBSTRUCTION) MoveStopReason reason) {
        return blockedGoal(reason, facts.hadHorizontalContact());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    private MoveOutcome blockedGoal(@InfoParam(ParamTag.OBSTRUCTION) MoveStopReason reason,
            @InfoParam(ParamTag.CONDITION) boolean horizontalApproach) {
        facts.stage(GOAL);
        facts.reason(reason);
        if (publicRequest && target != null && horizontalApproach
                && (reason == BLOCK_CLEARANCE || reason == ENTITY_CLEARANCE)) {
            return stopped(BLOCKED);
        }
        return BLOCKED;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private void resetRoute() {
        if (current != null) current.close();
        current = null;
        path = null;
        segment = 0;
        rolling = false;
        if (prefetchQuery != null) {
            prefetchQuery.cancel(false);
            prefetchQuery = null;
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private void maybePrefetch(@InfoParam(ParamTag.POSITION) Vec3d feet, MoveLiveScene terrain) {
        if (!relay || path == null || query != null || prefetchQuery != null || terrain == null) return;
        if (target == null || atTarget(feet, target)) return;
        var legEnd = relayLegEnd();
        if (legEnd == null) return;
        var prefetch = prefetchPlan != null ? prefetchPlan : plan;
        prefetchQuery = prefetch.apply(RouteRequest.prefetch(
                prefetchSearchParam(legEnd, terrain, resources.available())));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private Vec3d relayLegEnd() {
        if (destination != null) return destination;
        if (path == null || path.isEmpty()) return null;
        return path.get(path.size() - 1).getTo();
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private RouteRequestParam prefetchSearchParam(@InfoParam(ParamTag.POSITION) Vec3d legEnd, MoveLiveScene terrain,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy inventory) {
        Vec3d shift = legEnd.subtract(terrain.feet);
        Box3d bodyBox = shift.lengthSquared() == 0 ? terrain.bodyBox
                : new Box3d(terrain.bodyBox.minX() + shift.x(), terrain.bodyBox.minY() + shift.y(),
                        terrain.bodyBox.minZ() + shift.z(), terrain.bodyBox.maxX() + shift.x(),
                        terrain.bodyBox.maxY() + shift.y(), terrain.bodyBox.maxZ() + shift.z());
        Double landing = goal == null ? null : Double.valueOf(goal.landingRadius());
        return new RouteRequestParam(legEnd, target, goal == null ? null : goal.origin(), facts.first,
                goal == null ? null : goal.exploreDirection(),
                landing, goal != null && goal.hasReference(),
                goal == null ? null : goal.anchor(), facts.forwardAlongRequest(), publicRequest, requireWalkEnvelope,
                inventory, policy, bodyBox, Double.valueOf(terrain.standingHeight()),
                landing == null ? null : Double.valueOf(goal.travelRadius()), Double.valueOf(ARRIVAL_RADIUS));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private boolean absorbPrefetch(@InfoParam(ParamTag.POSITION) Vec3d feet, MoveLiveScene terrain) {
        if (prefetchQuery == null) return false;
        RouteResult result;
        try {
            result = prefetchQuery.getNow(null);
        } catch (CompletionException failure) {
            if (!(failure.getCause() instanceof TimeoutException)) throw failure;
            prefetchQuery = null;
            return false;
        }
        if (result == null) return false;
        if (result.getStatus() != SearchStatus.REACHED || result.getSimplified() == null
                || result.getSimplified().isEmpty()) {
            prefetchQuery = null;
            return false;
        }
        var nextDestination = result.getSelectedTarget() != null ? result.getSelectedTarget() : destination;
        if (terrain != null && publicRequest && nextDestination != null) {
            var reason = terrain.walkReason(nextDestination);
            if (reason != null) {
                prefetchQuery = null;
                return false;
            }
        }
        prefetchQuery = null;
        trace.route(result);
        path = result.getSimplified();
        segment = MoveRoutePursuit.segmentAfterProjection(path, feet);
        if (result.getSelectedTarget() != null) destination = result.getSelectedTarget();
        relay = target != null && destination != null && !target.equals(destination);
        if (current != null) current.close();
        current = null;
        rolling = false;
        facts.stage(EXECUTION);
        return true;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private MoveOutcome begin(@InfoParam(ParamTag.POSITION) Vec3d feet, MoveLiveScene terrain) {
        if (RouteRequest.rejectsRange(searchParam(feet, terrain, null))) {
            facts.stage(GOAL);
            return OUT_OF_RANGE;
        }
        if (publicRequest && target != null) {
            bestRelayDistance = Math.min(bestRelayDistance, feet.distanceTo(target));
        }
        if (goal != null) {
            var failure = goal.resolve(facts.first, facts);
            if (failure != null) return failure;
        }
        var choice = RouteRequest.begin(searchParam(feet, terrain, terrain == null ? null : resources.available()));
        requireWalkEnvelope = false;
        var request = choice.getRequest();
        policy = request.getPolicy();
        relay = choice.isRelay();
        facts.stage(SAMPLING);
        trace.planning();
        query = plan.apply(request);
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    private RouteRequestParam searchParam(@InfoParam(ParamTag.POSITION) Vec3d feet, MoveLiveScene terrain,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy inventory) {
        Double landing = goal == null ? null : Double.valueOf(goal.landingRadius());
        return new RouteRequestParam(feet, target, goal == null ? null : goal.origin(), facts.first,
                goal == null ? null : goal.exploreDirection(),
                landing, goal != null && goal.hasReference(),
                goal == null ? null : goal.anchor(), facts.forwardAlongRequest(), publicRequest, requireWalkEnvelope,
                inventory, policy, terrain == null ? null : terrain.bodyBox,
                terrain == null ? null : Double.valueOf(terrain.standingHeight()),
                landing == null ? null : Double.valueOf(goal.travelRadius()), Double.valueOf(ARRIVAL_RADIUS));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    private MoveOutcome rejected(@InfoParam(ParamTag.RESULT) RouteResult result,
            @InfoParam(ParamTag.RESULT) MoveOutcome outcome) {
        var rejection = result.getRejection();
        var stage = rejection == null ? SEARCH : MoveStage.valueOf(rejection.getStage().name());
        facts.stage(stage);
        if (rejection != null && rejection.getObstruction() != null) {
            var obstruction = rejection.getObstruction().name();
            if (stage == MoveStage.START && "BLOCK_CLEARANCE".equals(obstruction)) facts.reason("COLLISION");
            else facts.reason(rejection.getObstruction());
        }
        else if (relay && outcome == UNREACHABLE) facts.reason(NO_PROGRESS);
        else facts.reason(outcome);
        return stage == START || outcome == FAILED ? outcome : stopped(outcome);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    private MoveOutcome stopped(@InfoParam(ParamTag.REASON) MoveOutcome failure) {
        return publicRequest && target != null && facts.hasPushed()
                && facts.last.distanceTo(target) + PROGRESS_DISTANCE < facts.first.distanceTo(target)
                ? PARTIAL : failure;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private MoveOutcome verifyArrival(
            @InfoParam(ParamTag.POSITION) Vec3d feet,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d destination, MoveLiveScene terrain) {
        // A relay can advance the trip. Reaching only the speaker's old coordinates cannot complete it.
        if (resources.player != null && destination.equals(target)) return lostPlayer();
        if (publicRequest) {
            var reason = terrain.walkReason(destination);
            if (reason == null && !feet.equals(destination)) reason = terrain.walkReason(feet);
            if (reason != null) {
                return blockedGoal(reason);
            }
        }
        var failure = goal == null ? null : goal.verify(facts.first, feet, facts);
        if (failure == null && goal != null && goal.hasReference()) {
            facts.stage(EXECUTION);
            return goal.referenceArrival(facts.first, feet);
        }
        if (failure == null) facts.stage(EXECUTION);
        return failure == null ? ARRIVED : failure;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private static boolean atTarget(@InfoParam(ParamTag.POSITION) Vec3d feet,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target) {
        var difference = feet.subtract(target);
        return Math.abs(difference.y()) <= HEIGHT_TOLERANCE && difference.horizontal().length() <= ARRIVAL_RADIUS;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private boolean atLegDestination(@InfoParam(ParamTag.POSITION) Vec3d feet,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d legEnd) {
        if (legEnd == null) return false;
        if (target != null && legEnd.equals(target)) return atTarget(feet, legEnd);
        var difference = feet.subtract(legEnd);
        return Math.abs(difference.y()) <= HEIGHT_TOLERANCE
                && difference.horizontal().length() <= CORNER_RADIUS + HEIGHT_TOLERANCE;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private boolean permitted() {
        int blocks = 0;
        Vec3d previous = null;
        for (var step : path) {
            if (step == null || step.getFrom() == null || step.getTo() == null || step.getMovement() == null) return false;
            if (previous != null && !previous.equals(step.getFrom())) return false;
            previous = step.getTo();
            if (policy == null && step.getMovement() != WALK && step.getMovement() != STEP_UP
                    && step.getMovement() != STEP_DOWN) return false;
            if (goal != null && !goal.contains(facts.first, step.getTo())) return false;
            var delta = step.getTo().subtract(step.getFrom());
            double distance = Math.abs(delta.x()) + Math.abs(delta.z());
            if (!WalkTargets.finite(delta) || !Double.isFinite(distance)) return false;
            switch (step.getMovement()) {
                case PILLAR -> {
                    if (delta.y() != 1 || distance != 0) return false;
                    blocks++;
                }
                case BRIDGE, PARKOUR -> {
                    if (delta.y() != 0 || delta.x() * delta.z() != 0 || distance != Math.floor(distance)) return false;
                    if (step.getMovement() == BRIDGE) {
                        if (distance != 1) return false;
                        blocks++;
                    } else if (distance < 2 || distance > policy.getMaxGap() + 1) return false;
                }
                case STEP_UP, STEP_DOWN -> {
                    if (!WalkTargets.finite(delta)) return false;
                }
                case DROP -> { if (-delta.y() > MAX_DROP) return false; }
                default -> { }
            }
        }
        return blocks == 0 || blocks <= policy.getBlockBudget();
    }

    /** Public construction must lead onto an observed natural surface, never end in midair. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private Vec3d landing() {
        var first = path.get(segment);
        var direction = first.getTo().subtract(first.getFrom());
        for (int i = segment + 1; i < path.size(); i++) {
            var step = path.get(i);
            var offset = step.getTo().subtract(step.getFrom());
            if (step.getMovement() == first.getMovement()) {
                if (!direction.equals(offset)) return null;
                continue;
            }
            if (first.getMovement() == BRIDGE) {
                if (step.getMovement() != WALK && step.getMovement() != PARKOUR) return null;
                if (!direction.equals(offset.normalize())) return null;
                return step.getMovement() == WALK ? step.getFrom().add(direction) : step.getTo();
            }
            if (Math.abs(offset.x()) + Math.abs(offset.z()) != 1) return null;
            if (step.getMovement() == WALK && offset.y() == 0 || step.getMovement() == JUMP && offset.y() == 1) {
                return step.getTo();
            }
            return null;
        }
        return null;
    }

    private static RouteStep routeNext(List<RouteStep> path, int segment) {
        int index = segment + 1;
        while (index < path.size()) {
            var candidate = path.get(index);
            if (candidate.getMovement() == WALK
                    && candidate.getTo().subtract(candidate.getFrom()).horizontal().lengthSquared() <= EPSILON * EPSILON) {
                index++;
                continue;
            }
            return candidate;
        }
        return null;
    }

    @Override public void close() {
        actions.withdraw(owner);
        facts.discardPendingContact();
        previousFeet = null;
        if (query != null) {
            query.cancel(false);
            query = null;
            replanInterrupted = publicRequest && replans > 0;
        }
        if (prefetchQuery != null) {
            prefetchQuery.cancel(false);
            prefetchQuery = null;
        }
        if (publicRequest && path != null) {
            validateOnResume = true;
            if (current != null) current.pause();
        } else {
            resetRoute();
        }
    }
}
