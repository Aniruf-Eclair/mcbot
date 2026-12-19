package mcbot.platform.api.aniruf.embodiment;

import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentParam;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentResult;
import mcbot.platform.api.entity.EntityRef;

/**
 * Loader-neutral port for the companion {@link mcbot.platform.api.aniruf.AnirufRef} player body: create or resolve
 * without binding the {@link mcbot.platform.api.aniruf.AnirufSession}. Call {@link
 * mcbot.platform.api.aniruf.AnirufSession#bind} after a successful {@link #ensurePresent}.
 */
public interface AnirufEmbodiment {
    /** Returns the live companion player when online; does not spawn. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.OBSERVATION})
    Optional<EntityRef> resolvedBody();

    /**
     * Ensures the companion player exists in the world (spawns on the server thread when absent). Does not bind the
     * session.
     */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufEmbodimentResult ensurePresent(@InfoParam(ParamTag.GOAL) AnirufEmbodimentParam param);

    /**
     * Respawns the companion when dead or dying ({@code PlayerList#respawn} on Forge). Does not bind the session; after
     * success callers should {@link mcbot.platform.api.aniruf.AnirufSession#bind} when the entity instance may have
     * changed. Returns {@link mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentFailureCode#NOT_DEAD} when
     * the companion is absent or still alive.
     */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufEmbodimentResult respawn();

    /** Removes the companion player and releases platform resources (shutdown); pair with {@link
     * mcbot.platform.api.aniruf.AnirufSession#clear}. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    void release();
}