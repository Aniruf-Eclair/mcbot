package mcbot.platform.api.aniruf.control;

import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.control.domain.AnirufControlOfferParam;
import mcbot.platform.api.aniruf.motion.constant.AnirufMotionDefaults;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;

/** Picks the winning locomotion offer for one server tick. */
public final class AnirufControlResolver {

    private AnirufControlResolver() {}

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    public static AnirufControlState resolve(
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            @InfoParam(ParamTag.GOAL) List<AnirufControlOfferParam> offers) {
        if (offers == null || offers.isEmpty()) {
            return AnirufControlState.NEUTRAL;
        }
        AnirufControlOfferParam winner = null;
        for (AnirufControlOfferParam offer : offers) {
            if (offer == null || offer.getSourceId() == null || !hasValidLocomotion(offer)) {
                continue;
            }
            Long expires = offer.getExpiresAtWorldTime();
            if (expires != null && worldTime > expires) {
                continue;
            }
            if (winner == null || offer.getPriority() > winner.getPriority()) {
                winner = offer;
            } else if (offer.getPriority() == winner.getPriority()) {
                if (offer.getSourceId().compareTo(winner.getSourceId()) < 0) {
                    winner = offer;
                }
            }
        }
        if (winner == null) {
            return AnirufControlState.NEUTRAL;
        }
        if (winner.getWorldHeadingDeg() != null) {
            return AnirufControlState.worldMove(
                    winner.getWorldHeadingDeg(),
                    winner.getWorldMagnitude(),
                    Boolean.TRUE.equals(winner.getWorldSprint()),
                    Boolean.TRUE.equals(winner.getWorldSneak()),
                    winner.getSourceId());
        }
        AnirufLocomotionParam loco = winner.getLocomotion();
        double forward = clamp(loco.getForward());
        double strafe = clamp(loco.getStrafe());
        boolean sprint = Boolean.TRUE.equals(loco.getSprint());
        boolean sneak = Boolean.TRUE.equals(loco.getSneak());
        return AnirufControlState.active(forward, strafe, sprint, sneak, winner.getSourceId());
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private static boolean hasValidLocomotion(@InfoParam(ParamTag.GOAL) AnirufControlOfferParam offer) {
        Double heading = offer.getWorldHeadingDeg();
        Double magnitude = offer.getWorldMagnitude();
        if (heading == null && magnitude == null) {
            return offer.getLocomotion() != null;
        }
        return heading != null && Double.isFinite(heading) && magnitude != null && magnitude >= 0.0 && magnitude <= 1.0;
    }

    private static double clamp(double value) {
        if (value > AnirufMotionDefaults.FORWARD_STRAFE_INTENT_MAX) {
            return AnirufMotionDefaults.FORWARD_STRAFE_INTENT_MAX;
        }
        if (value < AnirufMotionDefaults.FORWARD_STRAFE_INTENT_MIN) {
            return AnirufMotionDefaults.FORWARD_STRAFE_INTENT_MIN;
        }
        return value;
    }
}
