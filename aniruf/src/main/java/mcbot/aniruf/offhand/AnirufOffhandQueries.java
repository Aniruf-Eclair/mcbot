package mcbot.aniruf.offhand;

import mcbot.aniruf.exception.AnirufException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.offhand.AnirufOffhandAccess;
import mcbot.platform.api.aniruf.inventory.offhand.domain.AnirufReadOffhandResult;

/** Gameplay helpers over {@link AnirufOffhandAccess}. */
public final class AnirufOffhandQueries {

    private AnirufOffhandQueries() {}

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    public static AnirufReadOffhandResult read(AnirufOffhandAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        AnirufException.required(access, "offhand");
        AnirufException.required(self, "self");
        return access.readOffhand(self);
    }

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.STATE})
    public static boolean isEmpty(AnirufOffhandAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        return read(access, self).getStack() == null;
    }
}