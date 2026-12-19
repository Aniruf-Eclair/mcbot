package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.MoveStage.*;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.*;
import static mcbot.aniruf.motion.scheduler.ActionLane.MOVEMENT;

import lombok.RequiredArgsConstructor;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.enums.MoveStopReason;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionWorldWalkParam;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.task.scheduler.TaskTierDefaults;

/** Fixed-heading ground movement. A paused dispatch retains the heading, progress and stopping decision. */
@RequiredArgsConstructor
public final class WalkRun implements MovementRun {
    private static final int PRIORITY = TaskTierDefaults.BEHAVIOR;

    @InfoParam(ParamTag.DIRECTION)
    private final double heading;
    @InfoParam(ParamTag.DISTANCE)
    private final double distance;
    @InfoParam(ParamTag.DIRECTION)
    private final Vec3d direction;
    private final AnirufActionScheduler actions;
    @InfoParam(ParamTag.OWNER)
    private final long owner;
    private final MoveResources resources;
    @InfoParam(ParamTag.EVIDENCE)
    private final MoveFacts facts;
    @InfoParam(ParamTag.PROGRESS)
    private double bestProgress;
    @InfoParam(ParamTag.QUANTITY)
    private int grantedFrames;
    @InfoParam(ParamTag.POSITION)
    private Vec3d previousFeet;
    private MoveStopReason stopping;

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    @Override public MoveOutcome tick(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body) {
        var terrain = new MoveLiveScene(resources);
        var feet = terrain.feet;
        if (!WalkTargets.finite(feet)) return INSUFFICIENT_DATA;
        facts.observe(feet);
        var motion = body.kinematics();
        var speed = new Vec3d(motion.velocity().x(), 0, motion.velocity().z());
        var observedVelocity = previousFeet == null ? null : feet.subtract(previousFeet).horizontal();
        previousFeet = feet;
        if (observedVelocity != null && observedVelocity.length() > speed.length()) speed = observedVelocity;
        double progress = facts.progress();
        facts.stage(facts.hasPushed() ? EXECUTION : START);
        double side = feet.subtract(facts.first).horizontal().subtract(direction.scale(progress)).length();
        if (!motion.onGround() || motion.inLava() || motion.inWater()) {
            facts.reason(motion.inLava() || motion.inWater() ? HAZARD : NO_SUPPORT);
            return stoppedOutcome(progress);
        }
        if (!WalkTargets.finite(speed)) return INSUFFICIENT_DATA;
        if (side > WALK_MAX_LATERAL_OFFSET || speed.length() > MAX_WALK_SPEED) {
            return stop(LEFT_LINE, speed, progress);
        }
        if (stopping != null) return stop(stopping, speed, progress);

        var current = terrain.walkReason(feet);
        if (current != null) return stop(current, speed, progress);
        // Verify the possible coasting envelope even when this tick only brakes.
        var coast = speed.scale(WALK_COAST_TICKS);
        boolean moving = speed.length() >= WALK_STOP_SPEED;
        var obstruction = moving ? terrain.sweep(coast) : null;
        if (obstruction != null) return stop(obstruction, speed, progress);
        double tolerance = Math.min(WALK_DISTANCE_TOLERANCE, distance / 5);
        double remaining = distance - progress;
        if (remaining <= tolerance) {
            if (observedVelocity == null || moving) return offer(0);
            if (remaining < -tolerance || !facts.hasPushed()) return stop(LEFT_LINE, speed, progress);
            return COMPLETED;
        }
        if (progress >= bestProgress + Math.min(PROGRESS_DISTANCE, distance / 5)) {
            bestProgress = progress;
            grantedFrames = 0;
        }
        if (grantedFrames >= STALL_FRAMES) return stop(NO_PROGRESS, speed, progress);

        // The fixed heading never corrects lateral drift.
        obstruction = terrain.sweep(coast.add(direction.scale(Math.min(WALK_LOOKAHEAD, remaining))));
        if (obstruction != null) return stop(obstruction, speed, progress);
        return offer(Math.min(1, remaining / BRAKE_DISTANCE));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private MoveOutcome stop(@InfoParam(ParamTag.REASON) MoveStopReason reason,
            @InfoParam(ParamTag.VELOCITY) Vec3d speed, @InfoParam(ParamTag.PROGRESS) double progress) {
        if (stopping == null) stopping = reason;
        facts.reason(stopping);
        if (speed.length() >= WALK_STOP_SPEED) return offer(0);
        return stoppedOutcome(progress);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private MoveOutcome stoppedOutcome(@InfoParam(ParamTag.PROGRESS) double progress) {
        if (facts.hasPushed() && progress > 0) return PARTIAL;
        return BLOCKED;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    private MoveOutcome offer(double magnitude) {
        var command = new MotionWorldWalkParam();
        command.setHeadingDeg(heading);
        command.setMagnitude(magnitude);
        actions.submit(new ActionOffer(owner, MOVEMENT, PRIORITY, sink -> {
            MotionActuation.applyWorldWalk(sink, "behavior.walk", PRIORITY, command);
            if (magnitude > 0) {
                grantedFrames++;
                facts.pushedHorizontally();
            }
        }));
        return null;
    }

    @Override public void close() {
        actions.withdraw(owner);
        facts.discardPendingContact();
        previousFeet = null;
    }
}
