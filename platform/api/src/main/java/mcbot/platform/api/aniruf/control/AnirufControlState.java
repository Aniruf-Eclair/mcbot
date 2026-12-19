package mcbot.platform.api.aniruf.control;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Winning locomotion input for one server tick, with world-relative input projected at travel time. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AnirufControlState {
    private static final double SPRINT_LOCAL_FORWARD_MIN = 0.8;

    public static final AnirufControlState NEUTRAL = new AnirufControlState(0.0, 0.0, false, false, true, null);

    @InfoParam(ParamTag.DIRECTION)
    double forward;
    @InfoParam(ParamTag.DIRECTION)
    double strafe;
    @InfoParam(ParamTag.STATUS)
    boolean sprint;
    @InfoParam(ParamTag.STATUS)
    boolean sneak;
    /** {@code true} when no contributor won; axes are zero and pose flags are cleared for travel input. */
    @InfoParam(ParamTag.STATUS)
    boolean neutral;
    @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY})
    String winningSourceId;
    @InfoParam(ParamTag.ORIENTATION)
    Double worldHeadingDeg;
    @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY})
    double worldMagnitude;

    public AnirufControlState(
            @InfoParam(ParamTag.DIRECTION)
            double forward,
                    @InfoParam(ParamTag.DIRECTION) double strafe,
                    @InfoParam(ParamTag.STATUS) boolean sprint,
                    @InfoParam(ParamTag.STATUS) boolean sneak,
                    @InfoParam(ParamTag.STATUS) boolean neutral,
                    @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) String winningSourceId) {
        this(forward, strafe, sprint, sneak, neutral, winningSourceId, null, 0.0);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public static AnirufControlState active(
            @InfoParam(ParamTag.DIRECTION)
            double forward,
                    @InfoParam(ParamTag.DIRECTION) double strafe,
                    @InfoParam(ParamTag.STATUS) boolean sprint,
                    @InfoParam(ParamTag.STATUS) boolean sneak,
                    @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) String winningSourceId) {
        return new AnirufControlState(forward, strafe, sprint, sneak, false, winningSourceId);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    static AnirufControlState worldWalk(
            @InfoParam(ParamTag.ORIENTATION) double headingDeg,
            @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY}) double magnitude,
            @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) String winningSourceId) {
        return worldMove(headingDeg, magnitude, false, false, winningSourceId);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public static AnirufControlState worldMove(
            @InfoParam(ParamTag.ORIENTATION) double headingDeg,
            @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY}) double magnitude,
            @InfoParam(ParamTag.STATUS) boolean sprintIntent,
            @InfoParam(ParamTag.STATUS) boolean sneak,
            @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) String winningSourceId) {
        return new AnirufControlState(
                0.0, 0.0, sprintIntent, sneak, false, winningSourceId,
                Math.IEEEremainder(headingDeg, 360.0), magnitude);
    }

    /** World walking leaves view control to the LOOK lane or the body's current heading. */
    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public boolean keepsView() {
        return worldHeadingDeg != null;
    }

    /** Projects world walking into local travel axes using the body's yaw after this tick's LOOK commits. */
    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public AnirufControlState forViewYaw(float yawDeg) {
        if (!keepsView()) {
            return this;
        }
        if (!Float.isFinite(yawDeg)) {
            return active(0.0, 0.0, false, sneak, winningSourceId);
        }
        double relativeYaw = Math.toRadians(Math.IEEEremainder(yawDeg, 360.0) - worldHeadingDeg);
        double localForward = Math.cos(relativeYaw) * worldMagnitude;
        double localStrafe = Math.sin(relativeYaw) * worldMagnitude;
        boolean appliedSprint = sprint && !sneak && localForward >= SPRINT_LOCAL_FORWARD_MIN;
        return active(localForward, localStrafe, appliedSprint, sneak, winningSourceId);
    }
}
