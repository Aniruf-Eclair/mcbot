package mcbot.aniruf.slice;

import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.slice.domain.AnirufSliceLaunchParam;
import mcbot.aniruf.slice.domain.AnirufSliceLaunchResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.slice.AnirufSlicePlan;
import mcbot.platform.api.aniruf.slice.AnirufSlicePlayers;

/** Gameplay-side helpers over platform slice playback (no loader types). */
public final class AnirufSliceLaunches {

    private AnirufSliceLaunches() {}

    /**
     * Installs {@link AnirufSlicePlayers#play(AnirufSlicePlan)} as the session tick driver.
     *
     * @param param optional launch metadata; may be {@code null}
     */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public static AnirufSliceLaunchResult launch(
            AnirufSession session, AnirufSlicePlan plan, @InfoParam(ParamTag.GOAL) AnirufSliceLaunchParam param) {
        AnirufException.required(session, "session");
        AnirufException.required(plan, "plan");
        session.setTickDriver(AnirufSlicePlayers.play(plan));
        AnirufSliceLaunchResult result = new AnirufSliceLaunchResult();
        if (param != null && param.getPlanLabel() != null) {
            result.setPlanLabel(param.getPlanLabel());
        }
        result.setDurationTicks(plan.maxEndExclusive());
        result.setLaunched(true);
        return result;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public static void play(AnirufSession session, AnirufSlicePlan plan) {
        launch(session, plan, null);
    }
}