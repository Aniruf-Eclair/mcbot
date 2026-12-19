package mcbot.platform.api.aniruf.frame;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

/**
 * Supplies {@link AnirufAccessPorts} for a bound {@link AnirufRef} when {@link AnirufActionFrame#commit} runs.
 */
public interface AnirufAccessPortSource {

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    AnirufAccessPorts ports(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self);
}