package mcbot.platform.api.aniruf.control;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.control.domain.AnirufControlOfferParam;

/** Collects locomotion offers for the current tick (side-effect free until session commit). */
public interface AnirufControlSink {

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.INTENTION})
    void offer(@InfoParam(ParamTag.GOAL) AnirufControlOfferParam offer);

    /** Withdraw a prior contributor by {@link AnirufControlOfferParam#getSourceId()}. */
    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    void revoke(@InfoParam(ParamTag.SOURCE) String sourceId);
}