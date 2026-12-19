package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.*;
import static mcbot.aniruf.motion.scheduler.ActionLane.INTERACT;
import static mcbot.aniruf.motion.scheduler.ActionLane.LOOK;
import static mcbot.aniruf.motion.scheduler.ActionLane.MOVEMENT;
import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;

import java.util.List;
import java.util.function.Consumer;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.enums.MoveStopReason;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLocomotionIntent;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.actuate.domain.MotionWorldMoveParam;
import mcbot.aniruf.motion.actuate.domain.MotionWorldWalkParam;
import mcbot.aniruf.motion.enums.GroundGait;
import mcbot.aniruf.motion.steer.RouteSteering;
import mcbot.aniruf.motion.steer.domain.RouteSprintEligibilityParam;
import mcbot.aniruf.interact.BlockPlacement;
import mcbot.aniruf.interact.domain.BlockPlacementFrameParam;
import mcbot.aniruf.motion.locomotion.IdentityMotionLocomotionShaper;
import mcbot.aniruf.motion.look.LookTurnMotionShaper;
import mcbot.aniruf.motion.look.MotionLookStepState;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.platform.api.aniruf.activity.domain.AnirufUseActivityParam;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;
import mcbot.platform.api.aniruf.interact.domain.AnirufPlacementParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.task.scheduler.TaskTierDefaults;

/** One observed edge. Only winning offers arm a launch, debit supplies or spend the stall budget. */
final class MoveSegment implements AutoCloseable {
    private static final int PRIORITY = TaskTierDefaults.BEHAVIOR;

    @InfoParam(ParamTag.TRAJECTORY)
    private final List<RouteStep> path;
    @InfoParam(ParamTag.CURRENT)
    private final int pathIndex;
    @InfoParam(ParamTag.TRAJECTORY)
    private final RouteStep step;
    @InfoParam(ParamTag.CURRENT)
    private final RouteStep next;
    private final AnirufActionScheduler actions;
    @InfoParam(ParamTag.OWNER)
    private final long owner;
    private final MoveResources resources;
    @InfoParam(ParamTag.EVIDENCE)
    private final MoveFacts facts;
    @InfoParam(ParamTag.GOAL)
    private final MoveGoal goal;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean rolling;
    @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
    private final Vec3d bank;
    private final LookTurnMotionShaper gaze;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean relayLeg;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d ultimateTarget;
    private final RouteSteering.UphillLook uphill = new RouteSteering.UphillLook();
    @InfoParam(ParamTag.DISTANCE)
    private double bestDistance = Double.POSITIVE_INFINITY;
    @InfoParam(ParamTag.QUANTITY)
    private int grantedFrames;
    private boolean droveLastFrame;
    private boolean carries;
    private boolean preciseCorner;
    @InfoParam(ParamTag.OBSTRUCTION)
    private MoveStopReason obstruction;
    @InfoParam(ParamTag.TIMESTAMP)
    private int tick;
    private int armed = -1;
    @InfoParam(ParamTag.STATUS)
    private int launched;
    @InfoParam(ParamTag.QUANTITY)
    private int airTicks;
    @InfoParam(ParamTag.GOAL)
    private AnirufPlacementParam placement;
    @InfoParam(ParamTag.STATUS)
    private boolean confirmed;
    private boolean closed;

    MoveSegment(List<RouteStep> path, int pathIndex, RouteStep step, RouteStep next, AnirufActionScheduler actions,
            long owner, MoveResources resources, MoveFacts facts, MoveGoal goal, boolean rolling, Vec3d bank,
            LookTurnMotionShaper gaze, boolean relayLeg, Vec3d ultimateTarget) {
        this.path = path;
        this.pathIndex = pathIndex;
        this.step = step;
        this.next = next;
        this.actions = actions;
        this.owner = owner;
        this.resources = resources;
        this.facts = facts;
        this.goal = goal;
        this.rolling = rolling;
        this.bank = bank;
        this.gaze = gaze;
        this.relayLeg = relayLeg;
        this.ultimateTarget = ultimateTarget;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    MoveOutcome advance(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body,
            @InfoParam(ParamTag.POSITION) Vec3d feet,
            @InfoParam(ParamTag.ORIENTATION) EntityView view, MoveLiveScene terrain,
            boolean acceptArrival, @InfoParam(ParamTag.VELOCITY) Vec3d groundVelocity) {
        tick++;
        boolean drove = droveLastFrame;
        droveLastFrame = false;
        obstruction = null;
        var mode = step.getMovement();
        var from = step.getFrom();
        var to = step.getTo();
        boolean grounded = body.kinematics().onGround();
        if (mode == PARKOUR && goal != null && !goal.contains(facts.first, feet)) {
            facts.reason(LEFT_LINE);
            return OFF_ROUTE;
        }
        if (!grounded && launched == 0 && mode != DROP && mode != STEP_DOWN) return UNSUPPORTED_TERRAIN;
        if (!grounded && ++airTicks > MAX_FLIGHT_TICKS) return STUCK;
        boolean airborne = airTicks > 0;
        if (launched != 0 && grounded && !airborne) return OFF_ROUTE;
        if (placement != null) {
            if (!placement.getItemId().equals(terrain.solid(placement.getTarget()))
                    || !confirmed && !resources.consumed(placement)) return PLACEMENT_FAILED;
            confirmed = true;
        }
        var remaining = to.subtract(feet);
        boolean descent = groundVelocity != null && (mode == DROP || mode == STEP_DOWN);
        boolean atLevel = Math.abs(remaining.y()) <= HEIGHT_TOLERANCE;
        boolean landed = grounded && atLevel && (mode != PARKOUR && mode != JUMP || airborne)
                && (mode != PILLAR && mode != BRIDGE || confirmed);
        double distance = remaining.horizontal().length();
        // A missed jump can land back on the launch bank at the expected height. Never walk
        // the remaining distance over an unbuilt gap.
        if (landed && mode == PARKOUR && (remaining.dot(to.subtract(from).normalize()) > LANDING_TOLERANCE
                || terrain.walkReason(feet) != null)) return OFF_ROUTE;
        // The nominal landing may already be behind us. Check the whole strip back to it,
        // including support at the actual feet, before accepting either a stop or a handoff.
        if (landed && descent && distance <= MAX_DEVIATION) {
            obstruction = groundReason(terrain, Vec3d.ZERO, remaining.horizontal());
            if (obstruction != null) return OFF_ROUTE;
        }
        if (landed && groundVelocity != null && canCarry(terrain, distance, groundVelocity, descent)) {
            carries = true;
            return ARRIVED;
        }
        if (landed && acceptArrival && distance <= (next == null ? ARRIVAL_RADIUS : CORNER_RADIUS)) {
            if (relayLeg && next == null) return ARRIVED;
            if (terrain == null || terrain.stand(to)) return ARRIVED;
        }
        if (landed && next != null && passThrough(body, feet, terrain)) return ARRIVED;
        if (deviated(feet) || grounded && !atLevel && (airborne || Math.abs(feet.y() - from.y()) > HEIGHT_TOLERANCE)) {
            return OFF_ROUTE;
        }
        if (bestDistance == Double.POSITIVE_INFINITY || drove && remaining.length() < bestDistance - PROGRESS_DISTANCE) {
            bestDistance = remaining.length();
            grantedFrames = 0;
        }
        if (grantedFrames >= STALL_FRAMES) {
            facts.reason(NO_PROGRESS);
            return STUCK;
        }
        if (!grounded && (feet.y() < Math.min(from.y(), to.y()) - HEIGHT_TOLERANCE
                || feet.y() > Math.max(from.y(), to.y()) + 1.5)) return OFF_ROUTE;

        if ((mode == BRIDGE || mode == PILLAR) && !confirmed) {
            return construct(body, terrain, view);
        }
        if ((mode == PARKOUR || mode == JUMP) && !airborne) {
            if (feet.subtract(from).horizontal().length() > MAX_DEVIATION || mode == JUMP && !terrain.launch(step)) {
                return OFF_ROUTE;
            }
            var direction = to.subtract(from);
            if (mode == PARKOUR && !terrain.launch(step)) return OFF_ROUTE;
            return jump(mode == PARKOUR, 1, direction);
        }
        if (!grounded && mode == PILLAR) return null;
        if (!grounded && mode == PARKOUR) {
            boolean thrust = to.subtract(from).length() >= 3 || tick - launched < SHORT_JUMP_THRUST;
            return drive(thrust ? 1 : 0, true, false);
        }
        if (!grounded && mode == JUMP && distance < .46) return brake();
        boolean correcting = landed && distance <= MAX_DEVIATION && mode != BRIDGE && mode != PILLAR;
        if (grounded && groundVelocity != null && (groundMode(mode) || correcting)) {
            return groundWalk(body, view, terrain, groundVelocity, remaining, acceptArrival);
        }
        if (grounded && terrain != null) {
            obstruction = descent ? terrain.walkReason(to) : terrain.approach(step);
            if (obstruction != null) {
                facts.reason(obstruction);
                return OFF_ROUTE;
            }
        }
        if (distance < .001 && acceptArrival) return brake();
        // A selected landing can be at the limit of a reference radius. Close the remaining
        // distance when the observed feet have not entered the requested area yet.
        double magnitude = Math.min(1, distance / BRAKE_DISTANCE);
        if (!acceptArrival) magnitude = Math.max(magnitude, ARRIVAL_CREEP_MAGNITUDE);
        if (descent) {
            var along = to.subtract(from).horizontal();
            if (along.lengthSquared() <= EPSILON * EPSILON) return brake();
            var axis = along.normalize();
            double ahead = remaining.dot(axis);
            if (ahead <= EPSILON) return brake();
            return steer(body, view, axis.scale(ahead), magnitude, false);
        }
        return steer(body, view, remaining, magnitude, false);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private boolean canCarry(MoveLiveScene terrain, @InfoParam(ParamTag.DISTANCE) double distance,
            @InfoParam(ParamTag.VELOCITY) Vec3d velocity, @InfoParam(ParamTag.CONDITION) boolean descent) {
        if (preciseCorner || next == null || !descent && !groundMode(step)
                || distance > (descent ? MAX_DEVIATION : CORNER_ENTRY_RADIUS)
                || velocity.lengthSquared() > MAX_MOVE_GROUND_SPEED * MAX_MOVE_GROUND_SPEED) return false;
        var incomingRaw = step.getTo().subtract(step.getFrom()).horizontal();
        if (!descent && groundMode(step) && next != null
                && (next.getMovement() == DROP || next.getMovement() == STEP_DOWN)) {
            var outgoingRaw = next.getTo().subtract(next.getFrom()).horizontal();
            if (outgoingRaw.lengthSquared() <= EPSILON * EPSILON) return false;
            var outgoing = outgoingRaw.normalize();
            var incoming = incomingRaw.lengthSquared() <= EPSILON * EPSILON ? outgoing : incomingRaw.normalize();
            if (velocity.dot(incoming) <= MOVE_STOP_SPEED || incoming.dot(outgoing) < DROP_CARRY_MIN_COS) return false;
            var offset = terrain.feet.subtract(step.getTo()).horizontal();
            double along = offset.dot(outgoing);
            if (offset.subtract(outgoing.scale(along)).length() > MAX_LATERAL_OFFSET) return false;
            if (terrain.walkReason(next.getTo()) != null) return false;
            if (goal != null && !goal.contains(facts.first, next.getTo())) return false;
            return true;
        }
        var outgoingRaw = next.getTo().subtract(next.getFrom()).horizontal();
        if (outgoingRaw.lengthSquared() <= EPSILON * EPSILON) return false;
        if (incomingRaw.lengthSquared() <= EPSILON * EPSILON) return false;
        var incoming = incomingRaw.normalize();
        var outgoing = outgoingRaw.normalize();
        if (!groundMode(next)) return false;
        if (descent) {
            var offset = terrain.feet.subtract(step.getTo()).horizontal();
            double ahead = offset.dot(incoming);
            if (incoming.dot(outgoing) < 1 - EPSILON || velocity.dot(incoming) < -MOVE_STOP_SPEED
                    || ahead < -CORNER_RADIUS || offset.subtract(incoming.scale(ahead)).length() > MAX_LATERAL_OFFSET
                    || next.getTo().subtract(terrain.feet).dot(outgoing) <= EPSILON) return false;
        } else if (velocity.dot(incoming) <= MOVE_STOP_SPEED || incoming.dot(outgoing) < -EPSILON) return false;
        var exit = exitAim(next, terrain.feet).subtract(terrain.feet).horizontal();
        preciseCorner = groundReason(terrain, velocity.scale(MOVE_COAST_TICKS), exit) != null;
        // During a bend the outgoing heading can take over before we reach the nominal corner.
        if (!preciseCorner && incoming.dot(outgoing) < 1 - EPSILON) {
            preciseCorner = groundReason(terrain, Vec3d.ZERO, outgoing.scale(exit.dot(outgoing))) != null;
        }
        return !preciseCorner;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean carries() {
        return carries;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    MoveStopReason obstruction() {
        return obstruction;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private MoveOutcome groundWalk(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body,
            @InfoParam(ParamTag.ORIENTATION) EntityView view, MoveLiveScene terrain,
            @InfoParam(ParamTag.VELOCITY) Vec3d velocity,
            @InfoParam({ParamTag.PROGRESS, ParamTag.POSITION}) Vec3d remaining, boolean acceptArrival) {
        boolean sprinting = wantSprint(body, view, terrain, velocity, remaining, acceptArrival);
        Vec3d aim;
        if (path != null && gaze != null) {
            Vec3d carrot = MoveRoutePursuit.carrot(path, pathIndex, terrain.feet, sprinting, step.getTo(), ultimateTarget);
            if (next == null && remaining.horizontal().length() <= ARRIVAL_RADIUS * 3) {
                carrot = step.getTo();
            }
            aim = carrot.subtract(terrain.feet).horizontal();
            if (aim.lengthSquared() <= EPSILON * EPSILON) {
                aim = remaining.horizontal();
            }
        } else if (rolling) {
            if (path != null && pathIndex > 0 && path.get(pathIndex - 1).getMovement() == DROP) {
                aim = step.getTo().subtract(terrain.feet).horizontal();
            } else {
                aim = exitAim(step, terrain.feet).subtract(terrain.feet).horizontal();
            }
        } else {
            aim = remaining.horizontal();
        }
        if (aim.lengthSquared() <= EPSILON * EPSILON) {
            return brake(actions, owner);
        }
        var direction = aim.normalize();
        var coast = velocity.scale(MOVE_COAST_TICKS);
        double horizontal = remaining.horizontal().length();
        double magnitude = next == null ? Math.min(1, horizontal / BRAKE_DISTANCE) : 1;
        if (!acceptArrival) {
            magnitude = Math.max(magnitude, ARRIVAL_CREEP_MAGNITUDE);
        }
        double lookahead = MOVE_GROUND_LOOKAHEAD;
        if (next == null && horizontal <= ARRIVAL_RADIUS * 4) {
            lookahead = Math.min(lookahead, Math.max(horizontal, ARRIVAL_RADIUS));
        }
        obstruction = groundReason(terrain, coast, direction.scale(magnitude * lookahead));
        if (obstruction != null && next != null) {
            var nextMode = next.getMovement();
            if (nextMode == PARKOUR || nextMode == JUMP) {
                double brake = RouteSteering.groundBrakeDistance(sprinting);
                if (horizontal < brake + lookahead) {
                    double headroom = horizontal - Math.max(0, coast.dot(remaining.horizontal().normalize()));
                    double reduced = Math.max(0, headroom / lookahead);
                    if (reduced < magnitude) {
                        magnitude = reduced;
                        obstruction = groundReason(terrain, coast, direction.scale(magnitude * lookahead));
                    }
                }
                if (obstruction == NO_SUPPORT) {
                    obstruction = null;
                }
            }
        }
        if (obstruction == LEFT_LINE && goal != null && goal.contains(facts.first, terrain.feet)
                && (velocity.lengthSquared() >= MOVE_STOP_SPEED * MOVE_STOP_SPEED || goal.hasReference())) {
            obstruction = null;
            return brake(actions, owner);
        }
        if (obstruction != null) {
            facts.reason(obstruction);
            return OFF_ROUTE;
        }
        return steer(body, view, aim, magnitude, sprinting);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private boolean wantSprint(EntitySnapshot body, EntityView view, MoveLiveScene terrain, Vec3d velocity,
            Vec3d remaining, boolean acceptArrival) {
        if (goal != null) {
            return false;
        }
        if (step.getMovement() != WALK
                || Math.abs(step.getTo().y() - step.getFrom().y()) > HEIGHT_TOLERANCE) {
            return false;
        }
        if (next != null && !groundMode(next.getMovement())) {
            return false;
        }
        if (next != null && next.getTo().y() < next.getFrom().y() - HEIGHT_TOLERANCE) {
            return false;
        }
        if (path != null && pathIndex > 0) {
            var previous = path.get(pathIndex - 1).getMovement();
            if (previous == DROP || previous == STEP_DOWN) {
                return false;
            }
        }
        if (!acceptArrival || remaining.horizontal().length() < PURSUIT_LOOKAHEAD_WALK) {
            return false;
        }
        if (ultimateTarget != null && atUltimateGoal(terrain.feet)) {
            return false;
        }
        Vec3d carrot = path == null ? step.getTo()
                : MoveRoutePursuit.carrot(path, pathIndex, terrain.feet, true, step.getTo(), ultimateTarget);
        var aim = carrot.subtract(terrain.feet).horizontal();
        if (aim.lengthSquared() <= EPSILON * EPSILON) {
            return false;
        }
        float heading = heading(aim);
        float yawError = (float) Math.IEEEremainder(heading - view.yaw(), 360);
        if (Math.abs(yawError) > SPRINT_MAX_YAW_ERROR_DEG) {
            return false;
        }
        var coast = velocity.scale(MOVE_COAST_TICKS);
        var thrust = aim.normalize().scale(MOVE_GROUND_LOOKAHEAD);
        if (groundReason(terrain, coast, thrust) != null) {
            return false;
        }
        var param = new RouteSprintEligibilityParam();
        param.setBodyCanSprint(MoveLocomotion.canSprint(resources.access.getDetails(), body));
        param.setClearanceClear(true);
        param.setHeadingWithinLimit(true);
        param.setYawErrorDeg(yawError);
        param.setMaxYawErrorDeg(SPRINT_MAX_YAW_ERROR_DEG);
        return RouteSteering.canEnableSprint(param);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private boolean atUltimateGoal(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        if (ultimateTarget == null) return false;
        var delta = feet.subtract(ultimateTarget);
        return Math.abs(delta.y()) <= HEIGHT_TOLERANCE && delta.horizontal().length() <= ARRIVAL_RADIUS;
    }

    /** Foot corrections are world-relative. Look along the route, even when backing up to an exact stop. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.POSTURE, MethodTag.INTENTION})
    private MoveOutcome steer(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body,
            @InfoParam(ParamTag.ORIENTATION) EntityView view,
            @InfoParam(ParamTag.DIRECTION) Vec3d aim, @InfoParam(ParamTag.QUANTITY) double magnitude,
            @InfoParam(ParamTag.STATUS) boolean sprinting) {
        if (magnitude == 0 || aim.horizontalDistanceSquared() <= EPSILON * EPSILON) return brake(actions, owner);
        Vec3d headingAim = aim;
        var horizontal = step.getTo().subtract(step.getFrom()).horizontal();
        if (horizontal.lengthSquared() <= EPSILON * EPSILON && next != null) {
            var outgoing = next.getTo().subtract(next.getFrom()).horizontal();
            if (outgoing.lengthSquared() > EPSILON * EPSILON) {
                headingAim = outgoing;
            }
        }
        final float headingYaw = heading(headingAim);
        var line = step.getTo().subtract(step.getFrom());
        Vec3d gazeLine = line;
        if (next != null && (next.getMovement() == DROP || next.getMovement() == STEP_DOWN)) {
            var outgoing = next.getTo().subtract(next.getFrom()).horizontal();
            if (outgoing.lengthSquared() > EPSILON * EPSILON) gazeLine = outgoing;
        } else if (line.horizontal().lengthSquared() <= EPSILON * EPSILON && next != null) {
            gazeLine = next.getTo().subtract(next.getFrom());
        }
        if (step.getMovement() == DROP || step.getMovement() == STEP_DOWN) {
            var flat = gazeLine.horizontal();
            if (flat.lengthSquared() > EPSILON * EPSILON) gazeLine = flat;
        }
        final Vec3d lookAlong = gazeLine;
        final Vec3d travelAim = aim;
        offer(MOVEMENT, sink -> {
            if (gaze == null) {
                if (needsTurn(view, travelAim)) look(sink, view, travelAim);
            } else if (needsTurn(view, lookAlong)) {
                look(sink, view, lookAlong);
            }
            worldMove(sink, headingYaw, magnitude, sprinting);
            pushed(true);
        }, LOOK);
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static void worldMove(AnirufTickSink sink, float heading, double magnitude, boolean sprinting) {
        if (sprinting) {
            var move = new MotionWorldMoveParam();
            move.setHeadingDeg((double) heading);
            move.setMagnitude(magnitude);
            move.setGait(GroundGait.SPRINT);
            MotionActuation.applyWorldMove(sink, "behavior.move", PRIORITY, move);
            return;
        }
        worldMotion(sink, heading, magnitude);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static boolean groundMode(@InfoParam(ParamTag.TRAJECTORY) RouteStep edge) {
        return groundMode(edge == null ? null : edge.getMovement());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static boolean groundMode(mcbot.aniruf.navigation.traversal.enums.Movement mode) {
        return mode == WALK || mode == STEP_UP || mode == STEP_DOWN;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private MoveStopReason groundReason(MoveLiveScene terrain, @InfoParam(ParamTag.POSITION) Vec3d coast,
            @InfoParam(ParamTag.POSITION) Vec3d thrust) {
        var feet = terrain.feet;
        if (goal != null && (!goal.contains(facts.first, feet) || !goal.contains(facts.first, feet.add(coast))
                || !goal.contains(facts.first, feet.add(thrust))
                || !goal.contains(facts.first, feet.add(coast).add(thrust)))) return LEFT_LINE;
        var mode = step.getMovement();
        var nextMode = next == null ? null : next.getMovement();
        if (mode == BRIDGE || mode == PILLAR || nextMode == BRIDGE || nextMode == PILLAR) {
            for (var delta : new Vec3d[] {thrust, coast}) {
                if (delta.lengthSquared() <= EPSILON * EPSILON) continue;
                var reason = terrain.sweep(delta);
                if (reason != null) return reason;
            }
            return null;
        }
        return terrain.groundSweep(coast, thrust);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static Vec3d exitAim(@InfoParam(ParamTag.TRAJECTORY) RouteStep edge,
            @InfoParam(ParamTag.POSITION) Vec3d feet) {
        var line = edge.getTo().subtract(edge.getFrom()).horizontal();
        var direction = line.normalize();
        double ahead = Math.max(0, feet.subtract(edge.getFrom()).dot(direction));
        return edge.getFrom().add(direction.scale(Math.min(line.length(), ahead + CORNER_EXIT_AIM)));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private MoveOutcome construct(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body, MoveLiveScene terrain,
            @InfoParam(ParamTag.ORIENTATION) EntityView view) {
        if (bank != null && step.getMovement() != BRIDGE && step.getMovement() != PILLAR) {
            var bankReason = terrain.walkReason(bank);
            if (bankReason != null && bankReason != NO_SUPPORT) return OFF_ROUTE;
        }
        var from = step.getFrom();
        var to = step.getTo();
        var base = terrain.below(from);
        var dest = terrain.below(to);
        String support = terrain.solid(base);
        if (support == null || !terrain.air(dest) || !terrain.stand(from)) return OFF_ROUTE;
        var use = resources.placement(base, dest, support);
        if (use == null) return OFF_ROUTE;
        boolean bridge = step.getMovement() == BRIDGE;
        if (bridge) {
            if (!terrain.clear(to)) return OFF_ROUTE;
            var direction = to.subtract(from);
            var offset = terrain.feet.subtract(from);
            double along = offset.dot(direction);
            double side = offset.z() * direction.x() - offset.x() * direction.z();
            if (along > BRIDGE_LIMIT || Math.abs(side) > MAX_LATERAL_OFFSET) return OFF_ROUTE;
            if (along < BRIDGE_EDGE) {
                if (turn(view, direction)) return null;
                return drive(BRIDGE_SPEED, false, true);
            }
        } else {
            if (terrain.feet.subtract(from).horizontal().length() > .21) return OFF_ROUTE;
            if (body.kinematics().onGround()) {
                if (!settled(body)) return brake();
                if (!terrain.launch(step)) return OFF_ROUTE;
                return jump(false, 0, to.subtract(from));
            }
            if (terrain.feet.y() < to.y() + .01) return null;
        }
        if (bank != null) {
            var bankReason = terrain.walkReason(bank);
            if (bankReason != null) return OFF_ROUTE;
        }
        use = resources.placement(base, dest, support);
        if (use == null) return OFF_ROUTE;
        var face = from.add(to.subtract(from).scale(.5)).subtract(new Vec3d(0, .5, 0));
        return place(use, face.subtract(terrain.eye), bridge);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private MoveOutcome place(@InfoParam(ParamTag.GOAL) AnirufUseParam use,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.POSITION}) Vec3d aim,
            @InfoParam(ParamTag.STATUS) boolean sneak) {
        if (use == null) return PLACEMENT_FAILED;
        var look = new MotionLookIntent();
        look.setYaw(heading(aim));
        look.setPitch((float) Math.toDegrees(Math.atan2(-aim.y(), aim.horizontal().length())));
        offer(MOVEMENT, sink -> {
            if (!resources.reserve()) return;
            placement = use.getPlacement();
            motion(sink, 0, false, sneak);
            MotionActuation.applyLook(sink, look);
            var activity = new AnirufUseActivityParam();
            activity.setRequestId(owner);
            activity.setUse(use);
            sink.activity().use(activity);
        }, LOOK, INTERACT, ActionLane.JUMP);
        return null;
    }

    /** Carry momentum only onto a checked, straight receiving bank. Keep turns and goals precise. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private boolean passThrough(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body,
            @InfoParam(ParamTag.POSITION) Vec3d feet, MoveLiveScene terrain) {
        if (step.getMovement() != PARKOUR && step.getMovement() != PILLAR) return false;
        var delta = next.getTo().subtract(next.getFrom());
        var direction = delta.horizontal().normalize();
        if (Math.abs(direction.x()) + Math.abs(direction.z()) != 1) return false;
        var offset = feet.subtract(step.getTo());
        var speed = body.kinematics().velocity();
        double ahead = offset.dot(direction);
        double side = offset.z() * direction.x() - offset.x() * direction.z();
        if (Math.abs(side) > MAX_LATERAL_OFFSET || speed.x() * direction.x() + speed.z() * direction.z() < -.001
                || Math.abs(speed.z() * direction.x() - speed.x() * direction.z()) > .04) return false;
        if (step.getMovement() == PILLAR) {
            return next.getMovement() == JUMP && delta.y() == 1 && ahead >= -.16 && ahead <= .205
                    && settled(body) && terrain.stand(next.getTo());
        }
        return next.getMovement() == WALK && delta.y() == 0 && step.getTo().subtract(step.getFrom()).dot(direction) > 0
                && ahead >= -.2 && ahead <= .95 && delta.length() - ahead >= LANDING_BUFFER
                && terrain.runway(step.getTo(), direction);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    static boolean settled(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body) {
        var velocity = body.kinematics().velocity();
        return Math.hypot(velocity.x(), velocity.z()) < SETTLED_SPEED;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private boolean deviated(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        var line = step.getTo().subtract(step.getFrom()).horizontal();
        var offset = feet.subtract(step.getFrom()).horizontal();
        double overrun = step.getMovement() == PARKOUR && airTicks > 0 ? MAX_OVERRUN : 0;
        var direction = line.normalize();
        double along = Math.max(0, Math.min(line.length() + overrun, offset.dot(direction)));
        return offset.subtract(direction.scale(along)).length() > MAX_DEVIATION;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static float heading(@InfoParam(ParamTag.DIRECTION) Vec3d direction) {
        return (float) Math.toDegrees(Math.atan2(-direction.x(), direction.z()));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private boolean turn(@InfoParam(ParamTag.ORIENTATION) EntityView view, @InfoParam(ParamTag.DIRECTION) Vec3d direction) {
        if (!needsTurn(view, direction)) return false;
        offer(LOOK, sink -> look(sink, view, direction));
        return true;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.POSTURE, MethodTag.ASSESSMENT})
    private boolean needsTurn(@InfoParam(ParamTag.ORIENTATION) EntityView view,
            @InfoParam(ParamTag.DIRECTION) Vec3d direction) {
        // Let eased turns finish the last few degrees before an aligned jump or bridge approach.
        double tolerance = gaze == null ? ALIGNMENT_DEGREES : Math.max(0.001, Math.ulp(view.yaw()));
        if (gaze == null && (step.getMovement() == JUMP || step.getMovement() == PARKOUR)) {
            tolerance = JUMP_ALIGNMENT_DEGREES;
        }
        return direction.horizontalDistanceSquared() > EPSILON * EPSILON
                && Math.abs(Math.IEEEremainder(heading(direction) - (double) view.yaw(), 360)) > tolerance;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.POSTURE, MethodTag.INTENTION})
    private void look(AnirufTickSink sink, @InfoParam(ParamTag.ORIENTATION) EntityView view,
            @InfoParam(ParamTag.DIRECTION) Vec3d direction) {
        var look = new MotionLookIntent();
        if (gaze == null) {
            double error = Math.IEEEremainder(heading(direction) - view.yaw(), 360);
            look.setYaw(view.yaw() + (float) Math.max(-TURN_DEGREES, Math.min(TURN_DEGREES, error)));
            MotionActuation.applyLook(sink, look);
            return;
        }
        // Only a granted LOOK advances the profile. A missed grant starts a fresh turn next time.
        gaze.beginIncrementalStep(this, tick, null);
        look.setYaw(heading(direction));
        MotionActuation.applyLook(sink, look, gaze, new MotionLookStepState(view.yaw(), view.pitch()));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    private MoveOutcome jump(@InfoParam(ParamTag.STATUS) boolean sprint,
            @InfoParam(ParamTag.DIRECTION) double forward, @InfoParam(ParamTag.DIRECTION) Vec3d direction) {
        // Pulses commit before staged control reaches doTick. Sprint must win the preceding frame too.
        offer(MOVEMENT, sink -> {
            if (sprint && armed != tick - 1) {
                motion(sink, 0, true, false);
                armed = tick;
            } else {
                motion(sink, forward, sprint, false);
                MotionActuation.applyJump(sink);
                if (direction != null) {
                    var look = new MotionLookIntent();
                    look.setYaw(heading(direction));
                    MotionActuation.applyLook(sink, look);
                }
                if (forward == 0) pushed(false);
                launched = tick;
            }
        }, LOOK, ActionLane.JUMP);
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private MoveOutcome brake() {
        return drive(0, false, false);
    }

    /** Keep the last leg heading while the next relay route is still sampling. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    static MoveOutcome relaySeamHeading(AnirufActionScheduler actions, @InfoParam(ParamTag.OWNER) long owner,
            @InfoParam(ParamTag.EVIDENCE) MoveFacts facts, @InfoParam(ParamTag.ORIENTATION) EntityView view,
            @InfoParam(ParamTag.TRAJECTORY) RouteStep lastStep) {
        if (lastStep == null || lastStep.getFrom() == null || lastStep.getTo() == null) return STUCK;
        var along = lastStep.getTo().subtract(lastStep.getFrom()).horizontal();
        if (along.lengthSquared() <= EPSILON * EPSILON) return brake(actions, owner);
        var direction = along.normalize();
        float yaw = heading(direction);
        actions.submit(new ActionOffer(owner, MOVEMENT, PRIORITY, sink -> {
            worldMotion(sink, yaw, 1);
            facts.pushedHorizontally();
        }));
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    static MoveOutcome brake(AnirufActionScheduler actions, @InfoParam(ParamTag.OWNER) long owner) {
        return brake(actions, owner, () -> {});
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    static MoveOutcome brake(AnirufActionScheduler actions, @InfoParam(ParamTag.OWNER) long owner, Runnable granted) {
        actions.submit(new ActionOffer(owner, MOVEMENT, PRIORITY, sink -> {
            worldMotion(sink, 0, 0);
            granted.run();
        }));
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static void worldMotion(AnirufTickSink sink,
            @InfoParam(ParamTag.DIRECTION) float heading, double magnitude) {
        var command = new MotionWorldWalkParam();
        command.setHeadingDeg((double) heading);
        command.setMagnitude(magnitude);
        MotionActuation.applyWorldWalk(sink, "behavior.move", PRIORITY, command);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private MoveOutcome drive(@InfoParam(ParamTag.DIRECTION) double forward,
            @InfoParam(ParamTag.STATUS) boolean sprint, @InfoParam(ParamTag.STATUS) boolean sneak) {
        offer(MOVEMENT, sink -> motion(sink, forward, sprint, sneak), LOOK);
        return null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void motion(AnirufTickSink sink,
            @InfoParam(ParamTag.DIRECTION) double forward,
            @InfoParam(ParamTag.STATUS) boolean sprint,
            @InfoParam(ParamTag.STATUS) boolean sneak) {
        var intent = new MotionLocomotionIntent();
        intent.setForward(forward);
        intent.setSprint(sprint);
        intent.setSneak(sneak);
        MotionActuation.applyLocomotion(sink, "behavior.move", PRIORITY, intent, IdentityMotionLocomotionShaper.INSTANCE);
        if (forward > 0) pushed(true);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void pushed(boolean horizontal) {
        if (horizontal) facts.pushedHorizontally();
        else facts.pushed();
        grantedFrames++;
        droveLastFrame = true;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    private void offer(
            @InfoParam(ParamTag.CATEGORY) ActionLane lane, Consumer<AnirufTickSink> commit,
            @InfoParam(ParamTag.CONDITION) ActionLane... required) {
        actions.submitTogether(new ActionOffer(owner, lane, PRIORITY, sink -> {
            if (closed) return;
            commit.accept(sink);
        }), required);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void pause() {
        if (gaze != null) gaze.clearIncrementalHistory();
        droveLastFrame = false;
        armed = -1;
    }

    @Override public void close() {
        closed = true;
    }
}
