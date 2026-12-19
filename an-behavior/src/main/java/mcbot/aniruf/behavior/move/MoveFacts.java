package mcbot.aniruf.behavior.move;

import mcbot.aniruf.behavior.move.domain.MoveResult;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.enums.MoveStage;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.entity.EntitySnapshot;

/** Facts observed on the server thread and carried across dispatches. */
public final class MoveFacts {
    @InfoParam(ParamTag.DISTANCE)
    private final Double requestedDistance;
    @InfoParam(ParamTag.DIRECTION)
    private final Vec3d direction;
    @InfoParam(ParamTag.POSITION)
    Vec3d first;
    @InfoParam(ParamTag.POSITION)
    Vec3d last;
    @InfoParam(ParamTag.EVIDENCE)
    int observations;
    @InfoParam(ParamTag.POSITION)
    private Vec3d selectedTarget;
    @InfoParam(ParamTag.POSITION)
    private Vec3d previousTarget;
    @InfoParam(ParamTag.QUANTITY)
    private int pushes;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private long sampleFrame;
    @InfoParam({ParamTag.SAMPLE_TICK, ParamTag.PROGRESS})
    private volatile long progressTick;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private long sampleWorldTime;
    @InfoParam(ParamTag.OBSTRUCTION)
    private boolean horizontalPushPending;
    @InfoParam(ParamTag.OBSTRUCTION)
    private boolean horizontalContact;
    @InfoParam(ParamTag.REASON)
    private String reason;
    @InfoParam(ParamTag.STATUS)
    private MoveStage stage = MoveStage.REQUEST;
    private double forwardAlongRequest;

    public MoveFacts(@InfoParam(ParamTag.DISTANCE) Double requestedDistance,
            @InfoParam(ParamTag.DIRECTION) Vec3d direction) {
        this.requestedDistance = requestedDistance;
        this.direction = direction;
    }

    double forwardAlongRequest() {
        return forwardAlongRequest;
    }

    void noteForward(Vec3d heading, Vec3d feet) {
        if (heading == null || first == null || feet == null) return;
        var delta = feet.subtract(first).horizontal();
        forwardAlongRequest = Math.max(forwardAlongRequest, delta.dot(heading));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void stage(@InfoParam(ParamTag.STATUS) MoveStage stage) {
        this.stage = stage;
        reason = null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void reason(@InfoParam(ParamTag.REASON) Enum<?> reason) {
        this.reason = reason.name();
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void reason(@InfoParam(ParamTag.REASON) String reason) {
        this.reason = reason;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    void observe(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        if (first == null) first = feet;
        last = feet;
        observations++;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void select(@InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target) {
        if (selectedTarget != null && !selectedTarget.equals(target)) previousTarget = selectedTarget;
        selectedTarget = target;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean hasPushed() {
        return pushes > 0;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean hadHorizontalContact() {
        return horizontalContact;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    int pushes() {
        return pushes;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void pushed() {
        pushes++;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void pushedHorizontally() {
        pushed();
        horizontalPushPending = true;
    }

    /** A winning offer runs after sampling, and its physics is visible on the next dispatch. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    public void sampleContact(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body,
            @InfoParam(ParamTag.EVIDENCE) long frame) {
        long worldTime = body.placement().worldGameTime();
        if (horizontalPushPending && frame == sampleFrame + 1 && worldTime == sampleWorldTime + 1
                && Boolean.TRUE.equals(body.kinematics().horizontalCollision())) {
            horizontalContact = true;
        }
        sampleFrame = frame;
        sampleWorldTime = worldTime;
        horizontalPushPending = false;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void discardPendingContact() {
        horizontalPushPending = false;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void noteHorizontalContact() {
        horizontalContact = true;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    void reachedRelay() {
        progressTick = sampleFrame;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    public long progressTick() {
        return progressTick;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    double progress() {
        return last.subtract(first).dot(direction);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    public static boolean succeeded(@InfoParam(ParamTag.RESULT) MoveOutcome outcome) {
        return outcome == MoveOutcome.ARRIVED || outcome == MoveOutcome.APPROACHED
                || outcome == MoveOutcome.COMPLETED;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    String stopReason(@InfoParam(ParamTag.RESULT) MoveOutcome outcome) {
        if (succeeded(outcome)) return null;
        if (reason == null) return outcome.name();
        if ("BLOCK_CLEARANCE".equals(reason) && horizontalContact) {
            return "COLLISION";
        }
        return reason;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    public MoveResult result(@InfoParam(ParamTag.RESULT) MoveOutcome outcome) {
        boolean success = succeeded(outcome);
        var reportedStage = stage;
        if (!success && (horizontalContact || stage == MoveStage.GOAL)
                && (reason != null && (reason.equals("BLOCK_CLEARANCE") || reason.equals("ENTITY_CLEARANCE")))) {
            reportedStage = MoveStage.GOAL;
        }
        return new MoveResult(outcome, success ? MoveStage.EXECUTION : reportedStage, hasPushed(), first, last,
                first == null ? null : first.distanceTo(last),
                requestedDistance, first == null || direction == null ? null : progress(),
                stopReason(outcome), selectedTarget, previousTarget,
                horizontalContact ? Boolean.TRUE : null);
    }
}
