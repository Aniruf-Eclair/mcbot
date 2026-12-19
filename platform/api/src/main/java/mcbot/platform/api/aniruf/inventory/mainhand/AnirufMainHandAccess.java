package mcbot.platform.api.aniruf.inventory.mainhand;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.mainhand.domain.AnirufReadMainHandResult;

/**
 * Server-side main-hand held item for the bound {@link AnirufRef} body.
 *
 * <p>Reflects the stack in the currently selected hotbar slot. Not the client attack/use input layer; invoke on the
 * server thread.
 */
public interface AnirufMainHandAccess {

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    AnirufReadMainHandResult readMainHand(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self);
}