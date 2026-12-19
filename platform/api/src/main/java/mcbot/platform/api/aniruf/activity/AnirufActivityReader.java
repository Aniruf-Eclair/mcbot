package mcbot.platform.api.aniruf.activity;

import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.activity.domain.AnirufActivityStateResult;

/** Observes in-flight activity state on the session binding. */
public interface AnirufActivityReader {

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    Optional<AnirufActivityStateResult> state(@InfoParam(ParamTag.IDENTITY) long requestId);
}