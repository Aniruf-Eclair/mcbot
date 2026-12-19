package mcbot.aniruf.embodiment;

import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodiment;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodimentListener;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodimentOutput;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentParam;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;

/** Owns the companion's binding policy for one server session. */
@RequiredArgsConstructor
public final class AnirufEmbodimentLifecycle implements AnirufEmbodimentListener {
    private final AnirufEmbodiment embodiment;
    private final AnirufSession session;
    private final AnirufEmbodimentOutput output;
    private boolean waitingForViewer;

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    @Override
    public void onStartupReady(boolean viewerPresent) {
        waitingForViewer = !viewerPresent;
        if (viewerPresent) ensureAndBind();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    @Override
    public void onViewerReady(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) PlayerRef viewer) {
        if (waitingForViewer) {
            waitingForViewer = false;
            ensureAndBind();
            return;
        }
        embodiment.resolvedBody().ifPresent(body -> output.syncToViewer(body, viewer));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    @Override
    public void onCompanionDeath() {
        bind(embodiment.respawn());
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    @Override
    public void onBodyReplaced(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef body) {
        session.bind(body);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private void ensureAndBind() {
        bind(embodiment.ensurePresent(AnirufEmbodimentParam.defaults()));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private void bind(@InfoParam(ParamTag.RESULT) AnirufEmbodimentResult result) {
        if (!result.isSuccess() || result.getBody() == null) {
            output.onBindFailed(result);
            return;
        }
        session.bind(result.getBody());
        output.onBound(result.getBody());
    }
}
