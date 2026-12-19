package mcbot.aniruf.equipment;

import mcbot.aniruf.exception.AnirufException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.equipment.AnirufEquipmentAccess;
import mcbot.platform.api.aniruf.inventory.equipment.domain.AnirufReadEquipmentResult;

/** Gameplay helpers over {@link AnirufEquipmentAccess}. */
public final class AnirufEquipmentQueries {

    private AnirufEquipmentQueries() {}

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    public static AnirufReadEquipmentResult read(AnirufEquipmentAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        AnirufException.required(access, "equipment");
        AnirufException.required(self, "self");
        return access.readEquipment(self);
    }

    /** {@code true} when head, chest, legs, and feet slots all hold a stack. */
    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.STATE})
    public static boolean isFullyArmored(AnirufEquipmentAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        AnirufReadEquipmentResult equipment = read(access, self);
        return equipment.getHead() != null
                && equipment.getChest() != null
                && equipment.getLegs() != null
                && equipment.getFeet() != null;
    }
}