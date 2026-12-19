package mcbot.platform.api.aniruf.inventory.offhand;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.offhand.domain.AnirufReadOffhandResult;

/**
 * Server-side off-hand held item for the bound {@link AnirufRef} body.
 *
 * <p>Not the client swap-key layer; invoke on the Minecraft server thread.
 */
public interface AnirufOffhandAccess {

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    AnirufReadOffhandResult readOffhand(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self);
}