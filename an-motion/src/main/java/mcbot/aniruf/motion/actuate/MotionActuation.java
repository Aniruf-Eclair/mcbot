package mcbot.aniruf.motion.actuate;

import mcbot.aniruf.motion.actuate.domain.MotionLocomotionIntent;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.actuate.domain.MotionWorldMoveParam;
import mcbot.aniruf.motion.actuate.domain.MotionWorldWalkParam;
import mcbot.aniruf.motion.enums.GroundGait;
import mcbot.aniruf.motion.exception.MotionException;
import mcbot.aniruf.motion.locomotion.MotionLocomotionShaper;
import mcbot.aniruf.motion.look.IdentityMotionLookShaper;
import mcbot.aniruf.motion.look.MotionLookShaper;
import mcbot.aniruf.motion.look.MotionLookStepState;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.control.AnirufControlOffers;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;
import mcbot.platform.api.aniruf.frame.AnirufActionFrame;
import mcbot.platform.api.aniruf.frame.AnirufActionKeys;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;

/**
 * Sole entry in {@code mod/an-motion} for writing motion-related slots on {@link AnirufActionFrame}.
 *
 * <p>Extension modules ({@code aniruf}, future gameplay) must not {@code frame.put} locomotion /
 * look / jump keys directly; route through this facade so shaping and humanization stay centralized.
 */
public final class MotionActuation {

    private MotionActuation() {}

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void applyLocomotion(
            AnirufTickSink sink,
                    @InfoParam(ParamTag.SOURCE) String sourceId,
                    @InfoParam(ParamTag.PRIORITY) int priority,
                    @InfoParam(ParamTag.GOAL) MotionLocomotionIntent intent, MotionLocomotionShaper shaper) {
        MotionException.required(sink, "sink");
        MotionException.required(intent, "intent");
        MotionException.required(shaper, "shaper");
        AnirufLocomotionParam param = shaper.shape(intent);
        sink.control().offer(AnirufControlOffers.of(sourceId, priority, param));
    }

    /** Offers fixed-direction ground movement while leaving the LOOK lane available. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void applyWorldWalk(AnirufTickSink sink,
            @InfoParam(ParamTag.SOURCE) String sourceId,
            @InfoParam(ParamTag.PRIORITY) int priority,
            @InfoParam(ParamTag.GOAL) MotionWorldWalkParam walk) {
        MotionException.required(sink, "sink");
        MotionException.required(walk, "walk");
        double heading = MotionException.required(walk.getHeadingDeg(), "headingDeg");
        double magnitude = MotionException.required(walk.getMagnitude(), "magnitude");
        if (!Double.isFinite(heading)) {
            throw MotionException.invalidArgument("headingDeg must be finite");
        }
        if (!(magnitude >= 0.0 && magnitude <= 1.0)) {
            throw MotionException.invalidArgument("magnitude must be in [0, 1]");
        }
        sink.control().offer(AnirufControlOffers.worldWalk(sourceId, priority, heading, magnitude));
    }

    /** Offers fixed-direction ground movement with sneak, walk, or sprint gait intent. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void applyWorldMove(AnirufTickSink sink,
            @InfoParam(ParamTag.SOURCE) String sourceId,
            @InfoParam(ParamTag.PRIORITY) int priority,
            @InfoParam(ParamTag.GOAL) MotionWorldMoveParam move) {
        MotionException.required(sink, "sink");
        MotionException.required(move, "move");
        double heading = MotionException.required(move.getHeadingDeg(), "headingDeg");
        double magnitude = MotionException.required(move.getMagnitude(), "magnitude");
        if (!Double.isFinite(heading)) {
            throw MotionException.invalidArgument("headingDeg must be finite");
        }
        if (!(magnitude >= 0.0 && magnitude <= 1.0)) {
            throw MotionException.invalidArgument("magnitude must be in [0, 1]");
        }
        GroundGait gait = move.getGait() == null ? GroundGait.WALK : move.getGait();
        boolean sneak = gait == GroundGait.SNEAK;
        boolean sprint = gait == GroundGait.SPRINT;
        sink.control().offer(AnirufControlOffers.worldMove(sourceId, priority, heading, magnitude, sprint, sneak));
    }

    /** @deprecated Prefer {@link #applyLocomotion(AnirufTickSink, String, int, MotionLocomotionIntent, MotionLocomotionShaper)}. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    @Deprecated
    public static void applyLocomotion(
            @InfoParam(ParamTag.EVIDENCE)
            AnirufActionFrame frame,
                    @InfoParam(ParamTag.GOAL) MotionLocomotionIntent intent, MotionLocomotionShaper shaper) {
        MotionException.required(frame, "frame");
        MotionException.required(intent, "intent");
        MotionException.required(shaper, "shaper");
        AnirufLocomotionParam param = shaper.shape(intent);
        frame.put(AnirufActionKeys.LOCOMOTION, param);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void applyJump(AnirufTickSink sink) {
        MotionException.required(sink, "sink").pulses().put(AnirufActionKeys.JUMP, new AnirufJumpParam());
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void applyLook(AnirufTickSink sink, @InfoParam(ParamTag.GOAL) MotionLookIntent intent) {
        applyLook(sink, intent, IdentityMotionLookShaper.INSTANCE, MotionLookStepState.unused());
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void applyLook(
            AnirufTickSink sink,
            @InfoParam(ParamTag.GOAL) MotionLookIntent intent,
            MotionLookShaper shaper,
            @InfoParam(ParamTag.STATUS) MotionLookStepState step) {
        MotionException.required(sink, "sink");
        MotionException.required(intent, "intent");
        MotionException.required(shaper, "shaper");
        MotionException.required(step, "step");
        sink.pulses().put(AnirufActionKeys.LOOK, shaper.shape(intent, step));
    }

    /** @deprecated Prefer {@link #applyLook(AnirufTickSink, MotionLookIntent)}. */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.INTENTION})
    @Deprecated
    public static void applyLook(@InfoParam(ParamTag.EVIDENCE) AnirufActionFrame frame,
            @InfoParam(ParamTag.GOAL) MotionLookIntent intent) {
        applyLook(frame, intent, IdentityMotionLookShaper.INSTANCE, MotionLookStepState.unused());
    }

    /** @deprecated Prefer {@link #applyLook(AnirufTickSink, MotionLookIntent, MotionLookShaper, MotionLookStepState)}. */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.INTENTION})
    @Deprecated
    public static void applyLook(
            @InfoParam(ParamTag.EVIDENCE) AnirufActionFrame frame,
            @InfoParam(ParamTag.GOAL) MotionLookIntent intent,
            MotionLookShaper shaper,
            @InfoParam(ParamTag.STATUS) MotionLookStepState step) {
        MotionException.required(frame, "frame");
        MotionException.required(intent, "intent");
        MotionException.required(shaper, "shaper");
        MotionException.required(step, "step");
        frame.put(AnirufActionKeys.LOOK, shaper.shape(intent, step));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void applyBodyTurn(AnirufTickSink sink, @InfoParam(ParamTag.GOAL) AnirufBodyTurnParam param) {
        MotionException.required(sink, "sink");
        MotionException.required(param, "param");
        sink.pulses().put(AnirufActionKeys.BODY_TURN, param);
    }

    /** @deprecated Prefer {@link #applyBodyTurn(AnirufTickSink, AnirufBodyTurnParam)}. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    @Deprecated
    public static void applyBodyTurn(@InfoParam(ParamTag.EVIDENCE) AnirufActionFrame frame,
            @InfoParam(ParamTag.GOAL) AnirufBodyTurnParam param) {
        MotionException.required(frame, "frame");
        MotionException.required(param, "param");
        frame.put(AnirufActionKeys.BODY_TURN, param);
    }
}
