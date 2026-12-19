package mcbot.platform.api.server;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.server.event.ServerEvent;

@FunctionalInterface
public interface ServerEventListener {

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    void onServerEvent(@InfoParam(ParamTag.EVIDENCE) ServerEvent event);
}