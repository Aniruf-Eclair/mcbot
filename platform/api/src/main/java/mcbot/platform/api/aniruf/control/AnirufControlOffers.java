package mcbot.platform.api.aniruf.control;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.control.domain.AnirufControlOfferParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;

/** Helpers for building control offers. */
public final class AnirufControlOffers {

    private AnirufControlOffers() {}

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public static AnirufControlOfferParam of(
            @InfoParam(ParamTag.SOURCE) String sourceId,
            @InfoParam(ParamTag.PRIORITY) int priority,
            @InfoParam(ParamTag.GOAL) AnirufLocomotionParam locomotion) {
        AnirufControlOfferParam offer = new AnirufControlOfferParam();
        offer.setSourceId(sourceId);
        offer.setPriority(priority);
        offer.setLocomotion(locomotion);
        return offer;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public static AnirufControlOfferParam worldWalk(
            @InfoParam(ParamTag.SOURCE) String sourceId,
            @InfoParam(ParamTag.PRIORITY) int priority,
            @InfoParam(ParamTag.ORIENTATION) double headingDeg, double magnitude) {
        return worldMove(sourceId, priority, headingDeg, magnitude, false, false);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public static AnirufControlOfferParam worldMove(
            @InfoParam(ParamTag.SOURCE) String sourceId,
            @InfoParam(ParamTag.PRIORITY) int priority,
            @InfoParam(ParamTag.ORIENTATION) double headingDeg,
            @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY}) double magnitude,
            @InfoParam(ParamTag.STATUS) boolean sprint,
            @InfoParam(ParamTag.STATUS) boolean sneak) {
        AnirufControlOfferParam offer = new AnirufControlOfferParam();
        offer.setSourceId(sourceId);
        offer.setPriority(priority);
        offer.setWorldHeadingDeg(headingDeg);
        offer.setWorldMagnitude(magnitude);
        offer.setWorldSprint(sprint);
        offer.setWorldSneak(sneak);
        return offer;
    }
}
