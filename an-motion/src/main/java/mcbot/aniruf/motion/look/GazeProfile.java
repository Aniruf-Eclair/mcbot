package mcbot.aniruf.motion.look;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Per-tick yaw and pitch caps for a {@link LookTurn}. Peaceful glances stay well below combat tracking.
 */
public enum GazeProfile {
    /** Idle open look and a fixed glance at a passing creature. */
    SOFT(6f, 3f),
    /** A player social glance spread across many ticks. Slower than combat, faster than idle. */
    SOCIAL(11f, 6f),
    /** Engage, counterattack, and task attack. Matches the historical 24°/16° look step. */
    COMBAT(24f, 16f);

    @InfoParam(ParamTag.CONSTRAINT)
    private final float yawLimit;
    @InfoParam(ParamTag.CONSTRAINT)
    private final float pitchLimit;

    GazeProfile(@InfoParam(ParamTag.CONSTRAINT) float yawLimit, @InfoParam(ParamTag.CONSTRAINT) float pitchLimit) {
        this.yawLimit = yawLimit;
        this.pitchLimit = pitchLimit;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public float yawLimit() {
        return yawLimit;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public float pitchLimit() {
        return pitchLimit;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public LookTurn lookTurn() {
        return new LookTurn(yawLimit, pitchLimit);
    }
}