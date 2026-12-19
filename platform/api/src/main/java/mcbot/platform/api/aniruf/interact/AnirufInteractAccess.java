package mcbot.platform.api.aniruf.interact;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseResult;

/**
 * Server-side use / interact for the bound {@link AnirufRef} body.
 *
 * <p>Maps to vanilla <strong>default right-click</strong> semantics: use block, interact with entity, or use held item
 * in air. Not the client input layer; call on the Minecraft server thread.
 */
public interface AnirufInteractAccess {

    /**
     * One use action. Specify at most one of block or entity in {@code param}; neither selects held-item use in air.
     */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufUseResult use(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufUseParam param);
}