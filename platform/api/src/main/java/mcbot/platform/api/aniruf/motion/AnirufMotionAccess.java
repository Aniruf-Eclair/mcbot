package mcbot.platform.api.aniruf.motion;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookResult;

/**
 * Server-side locomotion and facing for the bound {@link AnirufRef} body.
 *
 * <p>Maps to vanilla movement controls (WASD, sprint, sneak, jump, mouse look) as <strong>one logical server
 * action</strong> per call — not the client keybind or packet layer. Invoke on the Minecraft server thread.
 *
 * <p>At the platform layer, {@link mcbot.platform.api.aniruf.frame.AnirufActionFrame} may commit motion in parallel
 * with other slots on the same tick. {@code mod/task} channels may still enforce exclusivity above platform when
 * wired; platform does not require task arbitration to invoke these ports.
 */
public interface AnirufMotionAccess {

    /**
     * Apply sprint/sneak toggles and horizontal movement intent for this tick.
     *
     * <p>{@link AnirufLocomotionParam} uses {@code null} {@link Boolean} for sprint/sneak to mean <em>leave
     * unchanged</em> (tri-state).
     */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufLocomotionResult applyLocomotion(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufLocomotionParam param);

    /** One jump impulse when the body is on ground. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufJumpResult jump(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufJumpParam param);

    /**
     * Set head/eye facing ({@code yRot} / {@code xRot} in vanilla).
     *
     * <p>Does not by itself retarget {@code yBodyRot}; use {@link #turnBody} for torso-only rotation policy.
     */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufLookResult look(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufLookParam param);

    /**
     * Set body yaw ({@code yBodyRot}).
     *
     * <p>Head ({@code yRot}/{@code yHeadRot}) is left as-is unless the caller also invokes {@link #look}. Vanilla
     * clients interpolate head toward look independently of a one-off body yaw change.
     */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufBodyTurnResult turnBody(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufBodyTurnParam param);
}