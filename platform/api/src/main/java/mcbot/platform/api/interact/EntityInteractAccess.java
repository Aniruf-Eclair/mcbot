package mcbot.platform.api.interact;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.interact.domain.EntityUseParam;
import mcbot.platform.api.interact.domain.EntityUseResult;

/**
 * Server-side use / interact for any {@link EntityRef} actor (player, NPC body, companion, …).
 *
 * <p>Maps to vanilla <strong>default right-click</strong> semantics on the server: use block, interact with
 * entity, or use held item in air. Not the client input layer; call on the Minecraft server thread.
 *
 * <p>Line-of-sight shortcuts, gaze-before-use, or skipping the walk-up-to-target flow belong in gameplay
 * modules (e.g. {@code mod/aniruf}), not in platform.
 */
public interface EntityInteractAccess {

    /**
     * One use action for {@code actor}. Specify at most one of block or entity in {@code param}; neither selects
     * held-item use in air.
     */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    EntityUseResult use(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef actor,
            @InfoParam(ParamTag.GOAL) EntityUseParam param);
}