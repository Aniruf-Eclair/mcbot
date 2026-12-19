package mcbot.platform.api.server;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

@FunctionalInterface
public interface ServerIdleListener {
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    void onIdle(@InfoParam(ParamTag.CONSTRAINT) ServerIdleWindow window);
}
