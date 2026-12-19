package mcbot.platform.api.aniruf.embodiment;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;

/** Server-thread platform notifications and viewer synchronization for the companion. */
public interface AnirufEmbodimentOutput {
    /** The session has bound the body returned by creation or respawn. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    void onBound(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef body);

    /** Creation or respawn failed or returned no body. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    void onBindFailed(@InfoParam(ParamTag.RESULT) AnirufEmbodimentResult result);

    /** Refresh tracking and appearance of an existing companion for a joining player. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    void syncToViewer(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef body,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) PlayerRef viewer);
}
