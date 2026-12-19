package mcbot.platform.api.interact;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.interact.event.InteractEvent;

@FunctionalInterface
public interface InteractListener {

    @InfoMethod({MethodTag.INTERACTION, MethodTag.EVENT})
    void onInteract(@InfoParam(ParamTag.EVIDENCE) InteractEvent event);
}