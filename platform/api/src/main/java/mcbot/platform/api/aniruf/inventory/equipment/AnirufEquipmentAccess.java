package mcbot.platform.api.aniruf.inventory.equipment;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.equipment.domain.AnirufReadEquipmentResult;

/**
 * Server-side armor equipment slots for the bound {@link AnirufRef} body.
 *
 * <p>Head / chest / legs / feet only (vanilla armor slots). Invoke on the Minecraft server thread.
 */
public interface AnirufEquipmentAccess {

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    AnirufReadEquipmentResult readEquipment(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self);
}