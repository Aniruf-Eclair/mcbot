package mcbot.platform.api.aniruf.embodiment;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;

/** Companion lifecycle events delivered on the server thread for one server instance. */
public interface AnirufEmbodimentListener {
    /** Startup preparation completed with the current presence of any non-companion player. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    void onStartupReady(boolean viewerPresent);

    /** A non-companion player has finished joining and can receive entity updates. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    void onViewerReady(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) PlayerRef viewer);

    /** The companion's death has been processed and native respawn is safe. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    void onCompanionDeath();

    /** The previous binding was cleared and a live replacement or dimension change was verified. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    void onBodyReplaced(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef body);
}
