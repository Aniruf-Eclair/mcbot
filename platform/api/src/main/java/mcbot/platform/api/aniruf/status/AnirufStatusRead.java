package mcbot.platform.api.aniruf.status;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;

/** Server-thread status of the body currently bound to the session. */
public interface AnirufStatusRead {
    /** Returns a detached snapshot. Fails if the body is unbound, mismatched or unavailable. */
    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    AnirufStatusResult read(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self);
}
