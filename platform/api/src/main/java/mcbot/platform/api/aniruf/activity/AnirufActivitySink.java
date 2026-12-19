package mcbot.platform.api.aniruf.activity;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufMeleePressActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufUseActivityParam;

/** Submits or ends multi-tick activities for the current tick (inert until session commit). */
public interface AnirufActivitySink {

    @InfoMethod({MethodTag.BLOCK, MethodTag.DESTRUCTION, MethodTag.INTENTION})
    void dig(@InfoParam(ParamTag.GOAL) AnirufDigActivityParam param);

    @InfoMethod({MethodTag.COMBAT, MethodTag.INTENTION})
    void meleePress(@InfoParam(ParamTag.GOAL) AnirufMeleePressActivityParam param);

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION})
    void use(@InfoParam(ParamTag.GOAL) AnirufUseActivityParam param);

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    void release(@InfoParam(ParamTag.IDENTITY) long requestId);

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.ASSESSMENT})
    void cancel(@InfoParam(ParamTag.IDENTITY) long requestId);
}